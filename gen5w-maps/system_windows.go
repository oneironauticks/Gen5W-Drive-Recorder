package main

import (
	"syscall"
	"unsafe"
)

var kernel = syscall.NewLazyDLL("kernel32.dll")

// call runs a function of Windows. Without the directive, Go could move what the addresses in args point to before the function has written there.
//
//go:uintptrescapes
func call(name string, args ...uintptr) uintptr {
	r, _, _ := kernel.NewProc(name).Call(args...)
	return r
}

// drives lists the removable drives. Some USB drives say they are fixed: those are told by their format, which Windows doesn't use for its own disks.
func drives() []drive {
	const removable, fixed = 2, 3
	var xs []drive
	letters := call("GetLogicalDrives")
	for i := range 26 {
		if letters>>i&1 == 0 {
			continue
		}
		letter := string(rune('A'+i)) + ":"
		root, _ := syscall.UTF16PtrFromString(letter + `\`)
		kind := call("GetDriveTypeW", uintptr(unsafe.Pointer(root)))
		var name, kindOf [261]uint16
		if kind != removable && kind != fixed || call("GetVolumeInformationW", uintptr(unsafe.Pointer(root)), uintptr(unsafe.Pointer(&name[0])), 261, 0, 0, 0, uintptr(unsafe.Pointer(&kindOf[0])), 261) == 0 {
			continue // also a card reader without a card
		}
		d := drive{path: letter + `\`, name: letter, format: format(syscall.UTF16ToString(kindOf[:]))}
		if kind == fixed && d.format != "FAT32" && d.format != "exFAT" {
			continue
		}
		if s := syscall.UTF16ToString(name[:]); s != "" {
			d.name = s + " (" + letter + ")"
		}
		d.free, _ = freeSpace(d.path)
		xs = append(xs, d)
	}
	return xs
}

func freeSpace(folder string) (int64, bool) {
	p, err := syscall.UTF16PtrFromString(folder)
	var free uint64
	ok := err == nil && call("GetDiskFreeSpaceExW", uintptr(unsafe.Pointer(p)), uintptr(unsafe.Pointer(&free)), 0, 0) != 0
	return int64(free), ok
}

// ownWindow says whether this program is alone in its window, as after a double click.
func ownWindow() bool {
	var ids [2]uint32
	return call("GetConsoleProcessList", uintptr(unsafe.Pointer(&ids[0])), 2) == 1
}
