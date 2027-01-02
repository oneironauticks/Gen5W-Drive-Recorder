package main

import (
	"os"
	"strings"
	"syscall"
)

// drives lists what is mounted in /Volumes: no folders of the system disk, no network drives, nothing that is read-only or hidden.
func drives() []drive {
	const readOnly, local, hidden = 0x1, 0x1000, 0x100000
	var xs []drive
	names, _ := os.ReadDir("/Volumes")
	for _, n := range names {
		p := "/Volumes/" + n.Name()
		var s syscall.Statfs_t
		if !n.IsDir() || syscall.Statfs(p, &s) != nil || text(s.Mntonname[:]) != p || s.Flags&(readOnly|local|hidden) != local {
			continue
		}
		xs = append(xs, drive{p, n.Name(), format(text(s.Fstypename[:])), int64(s.Bavail) * int64(s.Bsize)})
	}
	return xs
}

func text(b []int8) string {
	var s strings.Builder
	for _, c := range b {
		if c == 0 {
			break
		}
		s.WriteByte(byte(c))
	}
	return s.String()
}
