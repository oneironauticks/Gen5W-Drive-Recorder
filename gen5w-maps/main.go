// gen5w-maps downloads map files for Gen5W Drive Recorder to a USB drive or a folder.
// It runs on Windows, macOS and Linux and needs nothing else installed.
package main

import (
	"bufio"
	"fmt"
	"os"
	"os/signal"
	"path/filepath"
	"runtime"
	"strings"
)

const version = "1.0.0"

var me = "gen5w-maps" // how the program is started, for the commands in the texts

func main() {
	in, out = bufio.NewReader(os.Stdin), os.Stdout
	asks, live = terminal(os.Stdin), terminal(os.Stdout)
	if file, err := os.Executable(); err == nil {
		if here, err := os.Getwd(); err == nil && filepath.Dir(file) == here { // unpacked and started in the same folder
			me = "." + string(filepath.Separator) + me
		}
	}
	quit := make(chan os.Signal, 1)
	signal.Notify(quit, os.Interrupt)
	go func() {
		<-quit
		fmt.Println()
		if loading.Load() {
			fmt.Println("Stopped. Get the same map to the same place again and it carries on from there.")
		}
		os.Exit(130)
	}()
	code := run(os.Args[1:])
	if ownWindow() { // started with a double click: the window would close at once
		fmt.Print("\nPress Enter to close. ")
		in.ReadString('\n')
	}
	os.Exit(code)
}

func terminal(f *os.File) bool {
	s, err := f.Stat()
	return err == nil && s.Mode()&os.ModeCharDevice != 0
}

// run does what the command line says and returns the exit code.
func run(args []string) int {
	err := command(args)
	if err == nil {
		return 0
	}
	fmt.Fprintln(out, err)
	return 1
}

func command(args []string) error {
	var words []string
	var to string
	help, number := false, false
	for i := 0; i < len(args); i++ {
		switch name, value, given := strings.Cut(args[i], "="); name {
		case "--to":
			if !given && i+1 < len(args) {
				i++
				value = args[i]
			}
			if to = value; to == "" {
				return stopf("--to needs a folder. For help: %s --help", me)
			}
		case "-h", "--help", "help":
			help = true
		case "--version", "version":
			number = true
		default:
			if strings.HasPrefix(name, "-") {
				return stopf("%s: no such option. For help: %s --help", name, me)
			}
			words = append(words, args[i])
		}
	}
	switch {
	case help:
		usage()
		return nil
	case number:
		fmt.Fprintln(out, "gen5w-maps", version)
		return nil
	case len(words) == 0 && !asks:
		usage()
		return nil
	case len(words) == 0:
		return get(nil, to)
	case words[0] == "get":
		return get(words[1:], to)
	case words[0] == "list":
		return list(words[1:])
	}
	if name := strings.Join(words, " "); match(name) != nil {
		return stopf("To download maps, add get: %s get %s", me, name)
	}
	return stopf("%s: no such command. For help: %s --help", words[0], me)
}

// rows prints lines of two columns.
func rows(heading string, pairs ...[2]string) {
	w := 0
	for _, p := range pairs {
		w = max(w, len(p[0]))
	}
	fmt.Fprintf(out, "\n%s\n", heading)
	for _, p := range pairs {
		fmt.Fprintln(out, strings.TrimRight(fmt.Sprintf("  %-*s  %s", w, p[0], p[1]), " "))
	}
}

func usage() {
	usb := "/Volumes/USB"
	switch runtime.GOOS {
	case "windows":
		usb = `E:\`
	case "linux":
		usb = "/media/$USER/USB"
	}
	fmt.Fprintf(out, "gen5w-maps %s\nDownloads maps for Gen5W Drive Recorder to a USB drive or a folder.\n", version)
	rows("Commands",
		[2]string{me, "pick countries or states and download them"},
		[2]string{me + " get <map>...", "download maps by name. For a region, you pick inside it"},
		[2]string{me + " list [region]", "show the regions, or the maps in a region and their sizes"},
		[2]string{me + " --help", "this help"},
		[2]string{me + " --version", "the version"})
	rows("Options",
		[2]string{"--to <folder>", "where to save. Without it you choose a USB drive or the current folder"})
	rows("Examples",
		[2]string{me + " get south-korea"},
		[2]string{me + " get kansai kanto --to " + usb},
		[2]string{me + " get europe"},
		[2]string{me + " list japan"})
	fmt.Fprintln(out, "\nRegions")
	show(allAreas, false, true)
	fmt.Fprintf(out, `
There are %d maps. To see the names of the maps in a region: %s list japan
The car holds about %s MB in all, and about %d MB for a single map, so pick only the places you will drive in.
If a download breaks off, run the same command again. It carries on from there.
Map data © OpenStreetMap contributors, ODbL 1.0. The map files are made by Mapsforge.
`, len(allMaps), me, group(roomAll), roomOne)
}

// list shows the regions, what is in a region, or the maps whose names contain a word.
func list(words []string) error {
	if len(words) == 0 {
		show(allAreas, false, true)
		fmt.Fprintf(out, "To see the maps in a region: %s list japan\n", me)
		return nil
	}
	word := strings.Join(words, " ")
	xs := match(word)
	if xs == nil {
		return stop(unknown(word))
	}
	if len(xs) == 1 && xs[0].area {
		xs = below(xs[0].Path)
	}
	show(xs, false, false)
	fmt.Fprintf(out, "To download: %s get <map>, with the name at the end of the line.\n", me)
	return nil
}
