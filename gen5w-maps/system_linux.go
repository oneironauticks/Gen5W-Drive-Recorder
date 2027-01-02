package main

import (
	"os"
	"path"
	"strings"
)

// drives lists what the desktop has mounted in /media or /run/media, except what is read-only.
func drives() []drive {
	var xs []drive
	b, _ := os.ReadFile("/proc/mounts")
	for l := range strings.Lines(string(b)) {
		f := strings.Fields(l)
		if len(f) < 4 || !strings.HasPrefix(f[1], "/media/") && !strings.HasPrefix(f[1], "/run/media/") || !strings.HasPrefix(f[3], "rw") {
			continue
		}
		p := strings.NewReplacer(`\040`, " ", `\011`, "\t", `\012`, "\n", `\134`, `\`).Replace(f[1])
		free, _ := freeSpace(p)
		xs = append(xs, drive{p, path.Base(p), format(f[2]), free})
	}
	return xs
}
