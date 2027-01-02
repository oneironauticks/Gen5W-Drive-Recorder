package main

import (
	"bufio"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"testing"
	"unsafe"
)

// TestWindow opens a console window of its own, as a double click does, types there and reads what the window shows.
func TestWindow(t *testing.T) {
	file := os.Getenv("GEN5W_WINDOW")
	if file == "" { // start this test once more, in the new window
		file = filepath.Join(t.TempDir(), "window.txt")
		t.Setenv("GEN5W_WINDOW", file)
		b, err := exec.Command("cmd", "/c", "start", "gen5w maps", "/wait", os.Args[0], "-test.run=TestWindow").CombinedOutput()
		text, _ := os.ReadFile(file)
		t.Logf("%v %s\n%s", err, b, text)
		contains(t, string(text), "own window true, asks true, live true, exit code 0", "go back: baden-württemberg", "Chosen: Kansai, Japan; Baden-Württemberg, Germany", "Baden-Württemberg, Germany  3 MB, done", "The maps are in") // written over the line with the progress
		return
	}
	fast, _, folder := world(t, aMap(20000, 3<<20))
	fast.cuts = []int{1 << 20}
	in, out = bufio.NewReader(os.Stdin), os.Stdout
	asks, live = terminal(os.Stdin), terminal(os.Stdout)
	press("japan\rkansai\rbaden-württemberg\r\r" + folder + "\r")
	code := run(nil)
	text := fmt.Sprintf("own window %v, asks %v, live %v, exit code %d\n%s", ownWindow(), asks, live, code, screen())
	os.WriteFile(file, []byte(text), 0o644)
}

// press types into this console.
func press(text string) {
	type key struct {
		kind, _                 uint16
		down                    int32
		count, code, scan, char uint16
		state                   uint32
	}
	var keys []key
	for _, c := range text {
		k := key{kind: 1, down: 1, count: 1, char: uint16(c)}
		if c == '\r' {
			k.code = '\r'
		}
		keys = append(keys, k)
		k.down = 0
		keys = append(keys, k)
	}
	var n uint32
	call("WriteConsoleInputW", os.Stdin.Fd(), uintptr(unsafe.Pointer(&keys[0])), uintptr(len(keys)), uintptr(unsafe.Pointer(&n)))
}

// screen gives the lines of this console down to the cursor.
func screen() string {
	var info struct {
		size, cursor [2]int16
		_            [7]int16
	}
	call("GetConsoleScreenBufferInfo", os.Stdout.Fd(), uintptr(unsafe.Pointer(&info)))
	var s strings.Builder
	for y := range info.cursor[1] + 1 {
		row := make([]uint16, max(info.size[0], 1))
		var n uint32
		call("ReadConsoleOutputCharacterW", os.Stdout.Fd(), uintptr(unsafe.Pointer(&row[0])), uintptr(len(row)), uintptr(y)<<16, uintptr(unsafe.Pointer(&n)))
		text := syscall.UTF16ToString(row[:n])
		if s.WriteString(strings.TrimRight(text, " ")); text == "" || strings.HasSuffix(text, " ") { // a full line goes on in the next one
			s.WriteString("\n")
		}
	}
	return s.String()
}
