//go:build darwin || linux

package main

import "syscall"

func freeSpace(folder string) (int64, bool) {
	var s syscall.Statfs_t
	if syscall.Statfs(folder, &s) != nil {
		return 0, false
	}
	return int64(s.Bavail) * int64(s.Bsize), true
}

func ownWindow() bool { return false }
