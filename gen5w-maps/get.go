package main

import (
	"cmp"
	"context"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"slices"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"
	"unicode/utf8"
)

// The mirror comes first because it is fast. The server of Mapsforge itself asks not to be used for many downloads.
var servers = []string{
	"https://ftp-stud.hs-esslingen.de/pub/Mirrors/download.mapsforge.org/maps/v5/",
	"https://download.mapsforge.org/maps/v5/",
}

const (
	windows = runtime.GOOS == "windows"
	tries   = 6 // so often in a row nothing may arrive
)

var (
	step    = int64(32 << 20)  // so often what has arrived is written out to the drive
	silence = 20 * time.Second // a server that sends nothing for this long is given up
	pause   = time.Second      // before the first new try. Every further one waits twice as long
	room    = freeSpace        // the tests put their own in
	flush   = (*os.File).Sync
	plugged = drives
	live    bool        // whether a line on the screen can be rewritten
	loading atomic.Bool // whether a download is running
)

// A drive is a USB drive that is plugged in.
type drive struct {
	path, name, format string
	free               int64
}

// head is what a map says about itself at its beginning: its size in bytes, and when it was made (in ms).
type head struct{ size, date int64 }

const headBytes = 60

func readHead(r io.Reader) (head, error) {
	b := make([]byte, headBytes)
	if _, err := io.ReadFull(r, b); err != nil {
		return head{}, err
	}
	h := head{int64(binary.BigEndian.Uint64(b[28:])), int64(binary.BigEndian.Uint64(b[36:]))}
	if string(b[:20]) != "mapsforge binary OSM" || h.size < headBytes {
		return head{}, stop("The server sent something that is not a map.")
	}
	return h, nil
}

// onDisk reads the head of a file and how many bytes of it are there.
func onDisk(name string) (h head, n int64) {
	f, err := os.Open(name)
	if err != nil {
		return
	}
	defer f.Close()
	if s, err := f.Stat(); err == nil {
		n = s.Size()
	}
	h, _ = readHead(f)
	return
}

// reply is the answer of a server. Reading from it fails when nothing comes for a while. The time in which a slow drive takes the bytes doesn't count.
type reply struct {
	*http.Response
	ctx   context.Context
	timer *time.Timer
}

func (r reply) Read(b []byte) (int, error) {
	r.timer.Reset(silence)
	n, err := r.Body.Read(b)
	r.timer.Stop()
	if err != nil && err != io.EOF {
		err = cmp.Or(context.Cause(r.ctx), err)
	}
	return n, err
}

// request asks for a part of a file, from a byte on.
func request(link, part string) (reply, error) {
	ctx, cancel := context.WithCancelCause(context.Background())
	timer := time.AfterFunc(silence, func() { cancel(stop("The server does not answer.")) })
	fail := func(err error) (reply, error) {
		timer.Stop()
		cancel(nil)
		return reply{}, err
	}
	q, err := http.NewRequestWithContext(ctx, "GET", link, nil)
	if err != nil {
		return fail(err)
	}
	q.Header.Set("User-Agent", "map-list")
	q.Header.Set("Range", "bytes="+part)
	r, err := http.DefaultClient.Do(q)
	timer.Stop()
	if err != nil {
		return fail(cmp.Or(context.Cause(ctx), err))
	}
	if r.StatusCode != http.StatusPartialContent && r.StatusCode != http.StatusOK {
		r.Body.Close()
		if r.StatusCode == http.StatusNotFound {
			return fail(stop("The server does not have this map."))
		}
		return fail(stopf("The server says: %s", r.Status))
	}
	return reply{r, ctx, timer}, nil
}

// An offer is a map on a server.
type offer struct {
	link string
	head
}

// look asks the servers for a map. The offers are of the newest version, those of the faster server first.
func look(e *entry) ([]offer, error) {
	var found []offer
	var why error
	for _, s := range servers {
		r, err := request(s+e.Path, fmt.Sprintf("0-%d", headBytes-1))
		if err != nil {
			why = cmp.Or(why, err)
			continue
		}
		h, err := readHead(r)
		r.Body.Close()
		if err != nil {
			why = cmp.Or(why, err)
			continue
		}
		found = append(found, offer{s + e.Path, h})
	}
	if found == nil {
		return nil, why
	}
	newest := slices.MaxFunc(found, func(a, b offer) int { return cmp.Compare(a.date, b.date) })
	return slices.DeleteFunc(found, func(o offer) bool { return o.head != newest.head }), nil
}

// get asks what is missing from the command line, and downloads.
func get(words []string, to string) error {
	var picked []*entry
	var err error
	if len(words) > 0 {
		picked, err = pick(words)
	} else {
		fmt.Fprintf(out, "The car holds about %s MB in all, and about %d MB for a single map. Pick only the places you will drive in.\n", group(roomAll), roomOne)
		picked, _, err = choose("Regions", below("."), nil, true)
	}
	if err != nil {
		return err
	}
	folder, usb, err := place(to)
	if err != nil {
		return err
	}
	return download(picked, folder, usb)
}

// place finds out where the maps go: a drive that is plugged in, or a folder. It never takes a drive by itself. usb = a drive the car can read.
func place(to string) (folder string, usb bool, err error) {
	for to == "" {
		ds := plugged()
		here, err := os.Getwd()
		if err != nil {
			return "", false, err
		}
		fmt.Fprintln(out, "\nWhere to save")
		for i, d := range ds {
			fmt.Fprintf(out, "%3d) USB drive %s  %s  %s free%s\n", i+1, d.name, d.format, space(d.free), d.warning())
		}
		fmt.Fprintf(out, "%3d) This folder  %s\n", len(ds)+1, here)
		typed, err := answer("Number or folder. Press Enter if you have just plugged in a USB drive: ")
		if err != nil {
			return "", false, err
		}
		n, err := strconv.Atoi(typed)
		switch {
		case err == nil && n >= 1 && n <= len(ds):
			to = ds[n-1].path
		case err == nil && n == len(ds)+1:
			to = here
		case typed != "":
			if to = plain(typed); !isFolder(to) {
				fmt.Fprintf(out, "%s: no such number or folder.\n", typed)
				to = ""
			}
		}
	}
	if windows && len(to) == 2 && to[1] == ':' { // E: alone means some folder on E:
		to += `\`
	}
	if folder, err = filepath.Abs(to); err != nil {
		return "", false, err
	}
	if !isFolder(folder) { // only one new folder at a time: a mistyped drive is not made
		if err := os.Mkdir(folder, 0o755); err != nil {
			return "", false, stopf("%s: there is no such folder, and it can't be made.", folder)
		}
	}
	usb = slices.ContainsFunc(plugged(), func(d drive) bool { return filepath.Clean(d.path) == folder && d.warning() == "" })
	return folder, usb, nil
}

func isFolder(name string) bool {
	s, err := os.Stat(name)
	return err == nil && s.IsDir()
}

// plain is a folder as typed or dragged into the window: without quotes and the \ before spaces.
func plain(s string) string {
	s = strings.Trim(s, `'"`)
	if !windows {
		s = strings.ReplaceAll(s, `\ `, " ")
	}
	if home, err := os.UserHomeDir(); err == nil && strings.HasPrefix(s, "~/") {
		s = filepath.Join(home, s[2:])
	}
	return s
}

// format gives the format of a drive the name people know.
func format(s string) string {
	switch strings.ToLower(s) {
	case "msdos", "vfat", "fat", "fat32":
		return "FAT32"
	case "exfat":
		return "exFAT"
	case "ntfs", "ntfs3", "fuseblk":
		return "NTFS"
	}
	return strings.ToUpper(s)
}

func space(bytes int64) string {
	if bytes >= 1e9 {
		return fmt.Sprintf("%.1f GB", float64(bytes)/1e9)
	}
	return fmt.Sprintf("%d MB", bytes/1e6)
}

// warning says if the car can't read the drive.
func (d drive) warning() string {
	if slices.Contains([]string{"FAT32", "exFAT", "NTFS", ""}, d.format) {
		return ""
	}
	return "  (the car can't read this format)"
}

// A job is a map that is to be downloaded to a file.
type job struct {
	*entry
	offers []offer
	err    error
	file   string
	done   int64 // so much of it is already in the .part file
}

// download gets the maps one after another. If one fails, the others still come.
func download(maps []*entry, folder string, usb bool) error {
	jobs := make([]*job, len(maps))
	var wait sync.WaitGroup
	for i, e := range maps {
		jobs[i] = &job{entry: e, file: filepath.Join(folder, e.ID+".map")}
		wait.Go(func() { jobs[i].offers, jobs[i].err = look(e) })
	}
	fmt.Fprintln(out)
	if live {
		line("Asking the map servers.")
	}
	wait.Wait()
	w := 0
	for _, j := range jobs {
		w = max(w, utf8.RuneCountInString(j.Name))
	}
	w = min(w, 31) // so the line with the numbers fits in 80 columns: one that wraps couldn't be written over
	label := func(e *entry) string {
		name := []rune(e.Name)
		if len(name) > w {
			name = append(name[:w-3:w-3], '.', '.', '.')
		}
		return fmt.Sprintf("%-*s", w, string(name))
	}
	var need int64
	var todo []*job
	failed := 0
	for _, j := range jobs {
		name := label(j.entry)
		if j.err != nil {
			failed++
			line(name + "  " + reason(j.err))
			newLine()
			continue
		}
		new := j.offers[0].head
		if h, n := onDisk(j.file); h == new && n == new.size {
			line(fmt.Sprintf("%s  already up to date (%s)", name, day(new)))
			newLine()
			continue
		}
		h, n := onDisk(j.file + ".part")
		if h == new {
			j.done = min(max(0, n-step), new.size) // the last piece may not have reached the drive
		}
		need += new.size - n // what lies there is used, or makes room
		todo = append(todo, j)
	}
	if free, ok := room(folder); ok && len(todo) > 0 && free < need+10e6 {
		line("")
		return stopf("Not enough room in %s: this needs %s, and %s is free.", folder, space(need+10e6), space(free))
	}
	loading.Store(true)
	for _, j := range todo {
		name := label(j.entry)
		err := j.fetch(name)
		if err != nil {
			failed++
			line(fmt.Sprintf("%s  %s", name, reason(err)))
		} else {
			line(fmt.Sprintf("%s  %s MB, done (%s)", name, megabytes(j.offers[0].size), day(j.offers[0].head)))
		}
		newLine()
		var full diskError
		if errors.As(err, &full) { // the drive is full or gone, so the rest would fail as well
			break
		}
	}
	loading.Store(false)
	if failed > 0 {
		return stop("\nNot every map arrived. Run the same command again and it carries on from there.")
	}
	then := "Copy them to the top folder of a USB drive (FAT32 or exFAT)."
	if usb {
		then = "Eject the USB drive from this computer."
	}
	fmt.Fprintf(out, "\nThe maps are in %s. %s\nThen plug the drive into the car and, on the Map tab of the app, press \"Manage maps\" and \"Copy from USB\" (app 1.0.6.1 or later).\n", folder, then)
	return nil
}

// diskError is an error of the drive, where another try does not help.
type diskError struct{ error }

// fetch downloads a map. The old map stays until the new one is complete. What has arrived stays in the .part file.
func (j *job) fetch(name string) error {
	size := j.offers[0].size
	f, err := os.OpenFile(j.file+".part", os.O_RDWR|os.O_CREATE, 0o644)
	if err != nil {
		return diskError{err}
	}
	defer f.Close()
	now := time.Now()
	m := meter{name: name, size: size, from: j.done, began: now, last: now}
	for failed := 0; j.done < size; {
		before := j.done
		err := j.take(f, j.offers[0].link, &m)
		var broken diskError
		if errors.As(err, &broken) {
			return err
		}
		if j.done >= size {
			break
		}
		if j.done > before {
			failed = 0
		}
		if failed++; failed == tries {
			return cmp.Or(err, error(io.ErrUnexpectedEOF))
		}
		j.offers = append(j.offers[1:], j.offers[0]) // the other server, if it has the same version
		line(fmt.Sprintf("%s  connection lost, trying again (%d/%d)", name, failed, tries-1))
		time.Sleep(pause << (failed - 1))
	}
	if err := cmp.Or(f.Truncate(size), flush(f), f.Close()); err != nil {
		return diskError{err}
	}
	if h, _ := onDisk(j.file + ".part"); h != j.offers[0].head {
		os.Remove(j.file + ".part")
		return stop("What arrived was not right, so it was deleted.")
	}
	if err := os.Rename(j.file+".part", j.file); err != nil {
		return diskError{err}
	}
	if d, err := os.Open(filepath.Dir(j.file)); err == nil { // so that the new name is on the drive as well
		d.Sync()
		d.Close()
	}
	return nil
}

// take reads from a server into the file until the map is complete or the connection ends.
func (j *job) take(f *os.File, link string, m *meter) error {
	size := j.offers[0].size
	r, err := request(link, fmt.Sprintf("%d-", j.done))
	if err != nil {
		return err
	}
	defer r.Body.Close()
	if r.StatusCode == http.StatusOK { // it can't send a part, so all of it comes again
		j.done, m.from = 0, 0
	} else if r.Header.Get("Content-Range") != fmt.Sprintf("bytes %d-%d/%d", j.done, size-1, size) {
		return stop("The map on the server has changed in the meantime.")
	}
	if err := f.Truncate(j.done); err != nil { // nothing of an older version may stay behind
		return diskError{err}
	}
	written := j.done
	b := make([]byte, 256<<10)
	for j.done < size {
		n, err := r.Read(b[:min(int64(len(b)), size-j.done)])
		if _, err := f.WriteAt(b[:n], j.done); err != nil {
			return diskError{err}
		}
		j.done += int64(n)
		if j.done-written >= step {
			if err := flush(f); err != nil {
				return diskError{err}
			}
			written = j.done
		}
		m.show(j.done)
		if err != nil {
			return err
		}
	}
	return nil
}

// megabytes is a size as in the list of maps: the smallest ones count as 1.
func megabytes(size int64) string { return group(int(max(1, (size+500000)/1000000))) }

func day(h head) string { return time.UnixMilli(h.date).UTC().Format(time.DateOnly) }

// reason is an error in words for the user.
func reason(err error) string {
	var s stop
	var u *url.Error
	switch {
	case errors.As(err, &s):
		return s.Error()
	case errors.As(err, &u):
		err = u.Err
	case errors.As(err, new(diskError)):
		return fmt.Sprintf("could not be saved: %v", err)
	}
	return fmt.Sprintf("could not be downloaded. Check the internet connection: %v", err)
}

// meter shows how far a download is.
type meter struct {
	name       string
	size, from int64
	began      time.Time
	last       time.Time
	tenth      int64
}

func (m *meter) show(done int64) {
	now := time.Now()
	if live && done < m.size && now.Sub(m.last) < 200*time.Millisecond || !live && done*10/m.size == m.tenth {
		return
	}
	m.last, m.tenth = now, done*10/m.size
	speed := float64(done-m.from) / max(now.Sub(m.began).Seconds(), 0.001)
	rest := int(float64(m.size-done) / max(speed, 1))
	line(fmt.Sprintf("%s  %3d%%  %s / %s MB  %.1f MB/s  %d:%02d left",
		m.name, done*100/m.size, group(int(done/1e6)), megabytes(m.size), speed/1e6, rest/60, rest%60))
}

var shown int // the width of the line that is on the screen now

// line writes over the line on the screen. Into a file every line stays.
func line(s string) {
	if live {
		fmt.Fprintf(out, "\r%-*s", shown, s)
		shown = utf8.RuneCountInString(s)
	} else if s != "" {
		fmt.Fprintln(out, s)
	}
}

// newLine leaves the line on the screen as it is.
func newLine() {
	if live {
		fmt.Fprintln(out)
	}
	shown = 0
}
