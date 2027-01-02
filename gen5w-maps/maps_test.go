package main

import (
	"bufio"
	"bytes"
	"encoding/binary"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"regexp"
	"slices"
	"strconv"
	"strings"
	"testing"
	"time"
)

// aMap makes a file that looks like a map of that day. Every byte after the head differs from its neighbours, so a wrong piece is noticed.
func aMap(day, size int) []byte {
	b := make([]byte, size)
	for i := range b {
		b[i] = byte(i*7 + i>>8*13 + day)
	}
	copy(b, "mapsforge binary OSM")
	binary.BigEndian.PutUint64(b[28:], uint64(size))
	binary.BigEndian.PutUint64(b[36:], uint64(day)*86400000)
	return b
}

// fake is a map server on this computer.
type fake struct {
	body   []byte
	cuts   []int  // the first answers break off after so many bytes
	dead   bool   // and after that nothing comes any more
	hang   bool   // instead of breaking off, the connection stays and nothing comes
	whole  bool   // it can't send a part of a file
	silent bool   // it takes the question and says nothing
	later  []byte // after the question for the head it has this map
	status int
	from   []int64 // where the answers began, without those to questions for the head
	sent   int
}

func (f *fake) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if f.silent {
		<-r.Context().Done()
		return
	}
	if f.status != 0 {
		w.WriteHeader(f.status)
		return
	}
	var from, to int64
	n, _ := fmt.Sscanf(r.Header.Get("Range"), "bytes=%d-%d", &from, &to)
	body := f.body
	if n < 2 && f.later != nil {
		body = f.later
	}
	size := int64(len(body))
	if n < 2 || to >= size {
		to = size - 1
	}
	if f.whole {
		from, to = 0, size-1
	} else {
		w.Header().Set("Content-Range", fmt.Sprintf("bytes %d-%d/%d", from, to, size))
	}
	b := body[from : to+1]
	w.Header().Set("Content-Length", strconv.Itoa(len(b)))
	if !f.whole {
		w.WriteHeader(http.StatusPartialContent)
	}
	if n == 2 {
		w.Write(b)
		return
	}
	f.from = append(f.from, from)
	if len(f.cuts) > 0 || f.dead {
		if len(f.cuts) > 0 {
			b, f.cuts = b[:min(len(b), f.cuts[0])], f.cuts[1:]
		} else {
			b = nil
		}
		f.sent += len(b)
		w.Write(b)
		w.(http.Flusher).Flush()
		if f.hang {
			<-r.Context().Done()
		}
		panic(http.ErrAbortHandler)
	}
	f.sent += len(b)
	w.Write(b)
}

var said *bytes.Buffer

// world sets up two servers with the same map and an empty folder.
func world(t *testing.T, body []byte) (fast, home *fake, folder string) {
	fast, home = &fake{body: body}, &fake{body: body}
	a, b := httptest.NewServer(fast), httptest.NewServer(home)
	said = new(bytes.Buffer)
	old := struct {
		servers []string
		step    int64
		silence time.Duration
		pause   time.Duration
		room    func(string) (int64, bool)
		plugged func() []drive
	}{servers, step, silence, pause, room, plugged}
	servers, step, silence, pause = []string{a.URL + "/", b.URL + "/"}, 1<<20, 300*time.Millisecond, time.Millisecond
	plugged = func() []drive { return nil }
	out, asks, live = said, false, false
	t.Cleanup(func() {
		a.Close()
		b.Close()
		servers, step, silence, pause, room, plugged = old.servers, old.step, old.silence, old.pause, old.room, old.plugged
	})
	return fast, home, t.TempDir()
}

func typed(lines ...string) {
	in, asks = bufio.NewReader(strings.NewReader(strings.Join(lines, "\n")+"\n")), true
}

func expect(t *testing.T, code int, args ...string) string {
	t.Helper()
	said.Reset()
	if got := run(args); got != code {
		t.Fatalf("%v: exit code %d, not %d\n%s", args, got, code, said)
	}
	return said.String()
}

func contains(t *testing.T, text string, parts ...string) {
	t.Helper()
	for _, p := range parts {
		if !strings.Contains(text, p) {
			t.Errorf("%q is missing in:\n%s", p, text)
		}
	}
}

// has checks that exactly these files are in the folder, and that they are the map.
func has(t *testing.T, folder string, body []byte, names ...string) {
	t.Helper()
	var found []string
	files, _ := os.ReadDir(folder)
	for _, f := range files {
		found = append(found, f.Name())
		if b, _ := os.ReadFile(filepath.Join(folder, f.Name())); strings.HasSuffix(f.Name(), ".map") && !bytes.Equal(b, body) {
			t.Errorf("%s is not the map of the server", f.Name())
		}
	}
	if !slices.Equal(found, names) {
		t.Errorf("in the folder: %v, not %v", found, names)
	}
}

func ids(xs []*entry) []string {
	var s []string
	for _, e := range xs {
		s = append(s, e.ID)
	}
	return s
}

func TestListIsTheListOfTheApp(t *testing.T) {
	for name, mine := range map[string][]byte{"regions.json": regionsJSON, "areas.json": areasJSON} {
		app, err := os.ReadFile("../android/app/src/main/assets/map/" + name)
		if err != nil {
			t.Skip("only this folder is here")
		}
		if !bytes.Equal(app, mine) {
			t.Errorf("copy %s from android/app/src/main/assets/map", name)
		}
	}
}

func TestNames(t *testing.T) {
	for _, e := range slices.Concat(allMaps, allAreas) {
		for _, w := range []string{strings.TrimSuffix(e.Path, ".map"), e.ID} {
			if xs := match(w); w != "georgia" && (len(xs) != 1 || xs[0] != e) { // a country and a state
				t.Errorf("%s gives %v, not %s", w, ids(xs), e.Path)
			}
		}
		if xs := match(strings.ToUpper(e.Name)); !slices.Contains(xs, e) || slices.ContainsFunc(xs, func(x *entry) bool { return !strings.HasPrefix(x.Name, e.Name) }) {
			t.Errorf("%s gives %v, not %s", e.Name, ids(xs), e.Path) // several only if the country comes in parts
		}
		if !e.area && e.up() != "." && !slices.ContainsFunc(allAreas, func(a *entry) bool { return a.Path == e.up() }) {
			t.Errorf("%s is in no area", e.Path)
		}
	}
	for w, want := range map[string]string{"georgia": "georgia us-georgia", "New York": "new-york", "barcelona": "cataluna", "Madrid": "madrid", "x": "", "": "", " ": "", "nowhere": ""} {
		if got := strings.Join(ids(match(w)), " "); got != want {
			t.Errorf("%s gives %q, not %q", w, got, want)
		}
	}
}

func TestChoose(t *testing.T) {
	world(t, nil)
	at := func(area, id string) string {
		return strconv.Itoa(slices.IndexFunc(below(area), func(e *entry) bool { return e.ID == id }) + 1)
	}
	go_ := func(area string, lines ...string) string {
		typed(lines...)
		xs, _, err := choose("", below(area), nil, true)
		if err != nil {
			return "stopped: " + strings.Join(ids(xs), " ")
		}
		return strings.Join(ids(xs), " ")
	}
	for _, c := range []struct{ got, want string }{
		{go_(".", at(".", "europe"), at("europe", "switzerland"), ""), "switzerland"},
		{go_("europe", at("europe", "norway")+" "+at("europe", "germany")+" "+at("europe", "austria"), at("europe/germany", "bayern")+","+at("europe/germany", "berlin"), ""), "norway bayern berlin austria"},
		{go_(".", "us", "texas", "new york, ohio", "b", "europe", "austria switzerland", "spain", "madrid", "b", "b", "south-korea", ""), "texas new-york ohio austria switzerland madrid south-korea"},
		{go_("europe", "", "99", "1 99", "x", "nowhere norway", "0", "b", "norway", "sweden", "norway", ""), "sweden"}, // wrong words take nothing. A map typed again is taken out
		{go_(".", "georgia", "2", ""), "us-georgia"},
		{go_(".", at(".", "asia"), "japan", "kansai", "b", at("asia", "taiwan"), ""), "kansai taiwan"}, // the numbers are those of Asia again
		{go_(".", "japan", "", "germany", "b", "peru", ""), "peru"},                                    // in and out again without choosing
		{go_(".", "japan", ""), "stopped: "},                                                           // an area alone is no choice
		{go_("asia/japan", "1 1", ""), "stopped: "},
	} {
		if c.got != c.want {
			t.Errorf("chose %q, not %q", c.got, c.want)
		}
	}
	said.Reset()
	go_("north-america/canada", "nunavut", "nunavut", "ontario", "")
	contains(t, said.String(), "2,146 MB!", "! marks a map over 700 MB", "1 map, 2,146 MB. The car holds about 1,000 MB in all", "Type a map again to take it out")
}

func TestCommands(t *testing.T) {
	_, _, folder := world(t, aMap(20000, 1000))
	expect(t, 0)
	contains(t, expect(t, 1, "kansai"), "gen5w-maps get kansai")
	contains(t, expect(t, 1, "nope"), "no such command")
	contains(t, expect(t, 1, "--nope"), "no such option")
	contains(t, expect(t, 1, "get", "--to"), "--to needs a folder")
	contains(t, expect(t, 1, "get", "kansai", "nowhere", "--to", folder), "nowhere")
	contains(t, expect(t, 1, "get", "kansai"), "--to")         // nobody to ask
	contains(t, expect(t, 1, "get", "japan"), "nobody to ask") // nor here
	contains(t, expect(t, 0, "--version"), "gen5w-maps "+version)
	has(t, folder, nil)
	contains(t, expect(t, 1, "list", "nowhere"), `No map matches "nowhere"`)
	contains(t, expect(t, 0, "list", "new"), "New York", "New Zealand")
}

func TestHelp(t *testing.T) {
	world(t, nil)
	text, regions := expect(t, 0, "--help"), expect(t, 0, "list")
	contains(t, text, "gen5w-maps get <map>...", "gen5w-maps list [region]", "gen5w-maps --help", "gen5w-maps --version", "--to <folder>", "1,000 MB", "OpenStreetMap")
	for _, args := range [][]string{{"-h"}, {"help"}, {"get", "--help"}, nil} {
		if expect(t, 0, args...) != text {
			t.Errorf("%v says something else than --help", args)
		}
	}
	for _, a := range allAreas {
		row := regexp.MustCompile(`(?m)^ +` + a.Name + ` +\d+ (countries|regions)  ` + a.ID + `$`)
		if !row.MatchString(text) || !row.MatchString(regions) {
			t.Errorf("%s is missing", a.ID)
		}
		inside := expect(t, 0, "list", a.ID)
		for _, e := range below(a.Path) {
			contains(t, inside, " "+e.ID+"\n")
		}
		text += inside
	}
	for l := range strings.Lines(text) {
		if len(l) > 120 {
			t.Errorf("too wide: %s", l)
		}
	}
	if regexp.MustCompile(`\p{Hangul}`).MatchString(text) { // the program speaks English only
		t.Error("there is Korean in the texts")
	}
}

func TestGet(t *testing.T) {
	body := aMap(20000, 5<<20+123)
	fast, home, folder := world(t, body)
	text := expect(t, 0, "get", "kansai", "kanto.map", "--to", folder)
	has(t, folder, body, "kansai.map", "kanto.map")
	contains(t, text, "Kansai, Japan", "5 MB, done (2024-10-04)", "Manage maps", "100%")
	if len(home.from) > 0 || fast.sent != 2*len(body) {
		t.Errorf("the fast server sent %d bytes, the other one was asked %d times", fast.sent, len(home.from))
	}
	contains(t, expect(t, 0, "get", "kansai", "--to", folder), "already up to date")
	if fast.sent != 2*len(body) {
		t.Error("the same map came again")
	}
	os.Truncate(filepath.Join(folder, "kansai.map"), 3<<20) // a copy that broke off
	expect(t, 0, "get", "kansai", "--to", folder)
	has(t, folder, body, "kansai.map", "kanto.map")
	newer := aMap(20100, 4<<20)
	fast.body, home.body = newer, newer
	expect(t, 0, "get", "kansai", "kanto", "--to", folder)
	has(t, folder, newer, "kansai.map", "kanto.map")
	contains(t, expect(t, 0, "get", "south-korea", "kansai", "kanto", "--to", filepath.Join(folder, "many")), "3 maps, 1,052 MB. The car holds about")
	expect(t, 0, "get", "us-georgia", "--to", filepath.Join(folder, "new"))
	has(t, filepath.Join(folder, "new"), newer, "us-georgia.map") // the name the app knows, not that of the server
	expect(t, 1, "get", "kansai", "--to", filepath.Join(folder, "no", "such"))
	expect(t, 1, "get", "kansai", "--to", filepath.Join(folder, "kansai.map"))
}

func TestLongNames(t *testing.T) {
	_, _, folder := world(t, aMap(20000, 9<<20))
	live = true
	text := expect(t, 0, "get", "North Holland (Amsterdam)", "mecklenburg-vorpommern", "--to", folder)
	contains(t, text, "\rNorth Holland (Amsterdam), N...  100%", "\rMecklenburg-Vorpommern, Germany  100%")
}

func TestPicksInARegion(t *testing.T) {
	body := aMap(20000, 1000)
	_, _, folder := world(t, body)
	typed("shikoku kansai", "")
	contains(t, expect(t, 0, "get", "japan", "taiwan", "--to", folder), "Chosen: Shikoku, Japan; Kansai, Japan\n2 maps, 377 MB. That should fit in the car.")
	has(t, folder, body, "kansai.map", "shikoku.map", "taiwan.map")
	typed("us", "ohio", "", folder)
	expect(t, 0)
	has(t, folder, body, "kansai.map", "ohio.map", "shikoku.map", "taiwan.map")
}

// Wherever a download breaks, the old map stays, and the next one only fetches the rest.
func TestResume(t *testing.T) {
	old, body := aMap(19000, 7<<20), aMap(20000, 10<<20)
	fast, home, folder := world(t, old)
	expect(t, 0, "get", "kansai", "--to", folder)
	has(t, folder, old, "kansai.map")
	fast.body, home.body, fast.from = body, body, nil
	fast.cuts, home.cuts = []int{3 << 20}, []int{3 << 20}
	expect(t, 0, "get", "kansai", "--to", folder) // broke off twice, and went on by itself
	has(t, folder, body, "kansai.map")
	if fmt.Sprint(fast.from, home.from) != fmt.Sprint([]int64{0, 6 << 20}, []int64{3 << 20}) {
		t.Errorf("started at %v and %v", fast.from, home.from)
	}

	os.Remove(filepath.Join(folder, "kansai.map"))
	fast.cuts, home.cuts = slices.Repeat([]int{1 << 19}, tries), slices.Repeat([]int{1 << 19}, tries)
	expect(t, 0, "get", "kansai", "--to", folder) // breaks off all the time, but something arrives every time
	has(t, folder, body, "kansai.map")

	os.WriteFile(filepath.Join(folder, "kansai.map"), old, 0o644)
	fast.cuts, fast.dead, home.dead = []int{6 << 20}, true, true
	contains(t, expect(t, 1, "get", "kansai", "--to", folder), "trying again (5/5)", "carries on from there")
	if b, _ := os.ReadFile(filepath.Join(folder, "kansai.map")); !bytes.Equal(b, old) {
		t.Error("the old map is gone")
	}
	fast.dead, home.dead, fast.from = false, false, nil
	expect(t, 0, "get", "kansai", "--to", folder)
	has(t, folder, body, "kansai.map")
	if fmt.Sprint(fast.from) != fmt.Sprint([]int64{5 << 20}) { // the last piece comes again: it may not have reached the drive
		t.Errorf("started at %v", fast.from)
	}
}

// What is left of a download must never end up in another version.
func TestLeftovers(t *testing.T) {
	old, body := aMap(19000, 9<<20), aMap(20000, 8<<20)
	fast, home, folder := world(t, body)
	file := filepath.Join(folder, "kansai.map")
	for name, left := range map[string][]byte{"an older version": old, "the end is missing": body[:5<<20], "the last piece is damaged": append(slices.Clone(body[:5<<20]), make([]byte, 1<<20)...), "longer than the map": append(slices.Clone(body), 1, 2, 3), "only a few bytes": []byte("mapsforge"), "nothing": {}} {
		os.Remove(file)
		os.WriteFile(file+".part", left, 0o644)
		expect(t, 0, "get", "kansai", "--to", folder)
		if b, _ := os.ReadFile(file); !bytes.Equal(b, body) {
			t.Errorf("%s: a wrong map", name)
		}
	}
	// the new version breaks off while the longer part of an old one is there
	os.Remove(file)
	os.WriteFile(file+".part", old, 0o644)
	fast.cuts, fast.dead, home.dead = []int{2 << 20}, true, true
	expect(t, 1, "get", "kansai", "--to", folder)
	fast.dead, home.dead = false, false
	expect(t, 0, "get", "kansai", "--to", folder)
	has(t, folder, body, "kansai.map")
}

func TestServers(t *testing.T) {
	old, body := aMap(20000, 1<<20), aMap(20100, 1<<20)
	get := func(t *testing.T, code int, change func(fast, home *fake), maps ...string) (string, *fake, *fake, string) {
		fast, home, folder := world(t, body)
		change(fast, home)
		began := time.Now()
		if maps == nil {
			maps = []string{"kansai"}
		}
		text := expect(t, code, append([]string{"--to", folder, "get"}, maps...)...)
		if time.Since(began) > 5*time.Second {
			t.Error("took too long")
		}
		return text, fast, home, folder
	}
	t.Run("the fast one is behind", func(t *testing.T) {
		_, fast, _, folder := get(t, 0, func(fast, home *fake) { fast.body = old })
		has(t, folder, body, "kansai.map")
		if fast.sent > 0 {
			t.Error("took the old version")
		}
	})
	t.Run("the fast one is ahead", func(t *testing.T) {
		_, _, _, folder := get(t, 0, func(fast, home *fake) { home.body = old })
		has(t, folder, body, "kansai.map")
	})
	t.Run("the fast one is broken", func(t *testing.T) {
		_, _, _, folder := get(t, 0, func(fast, home *fake) { fast.status = 503 })
		has(t, folder, body, "kansai.map")
	})
	t.Run("the fast one is silent", func(t *testing.T) {
		_, _, _, folder := get(t, 0, func(fast, home *fake) { fast.silent = true })
		has(t, folder, body, "kansai.map")
	})
	t.Run("it falls silent on the way", func(t *testing.T) {
		text, _, home, folder := get(t, 0, func(fast, home *fake) { fast.cuts, fast.hang = []int{1 << 19}, true })
		contains(t, text, "trying again (1/5)")
		has(t, folder, body, "kansai.map")
		if fmt.Sprint(home.from) != fmt.Sprint([]int64{1 << 19}) {
			t.Errorf("the other server began at %v", home.from)
		}
	})
	t.Run("the drive is slower than the patience", func(t *testing.T) {
		old := flush
		flush = func(f *os.File) error { time.Sleep(2 * silence); return f.Sync() }
		defer func() { flush = old }()
		text, _, _, folder := get(t, 0, func(fast, home *fake) { fast.body = aMap(20100, 3<<20); home.body = fast.body })
		if strings.Contains(text, "trying again") {
			t.Error("took a slow drive for a silent server")
		}
		has(t, folder, aMap(20100, 3<<20), "kansai.map")
	})
	t.Run("they can't send a part", func(t *testing.T) {
		_, _, _, folder := get(t, 0, func(fast, home *fake) { fast.whole, home.whole, fast.cuts = true, true, []int{1 << 19} })
		has(t, folder, body, "kansai.map")
	})
	t.Run("the map changes on the way", func(t *testing.T) {
		text, _, _, folder := get(t, 1, func(fast, home *fake) { fast.later = aMap(20200, 2<<20); home.later = fast.later })
		contains(t, text, "has changed in the meantime")
		has(t, folder, body, "kansai.map.part")
		text, _, _, folder = get(t, 1, func(fast, home *fake) { fast.later = aMap(20200, 1<<20); home.later = fast.later }) // of the same size
		contains(t, text, "was not right")
		has(t, folder, body)
	})
	t.Run("the map is gone", func(t *testing.T) {
		text, _, _, folder := get(t, 1, func(fast, home *fake) { fast.status, home.status = 404, 404 })
		contains(t, text, "does not have this map")
		has(t, folder, body)
	})
	t.Run("not a map", func(t *testing.T) {
		text, _, _, folder := get(t, 1, func(fast, home *fake) {
			fast.body = bytes.Repeat([]byte("<html>busy</html>"), 9)
			home.body = fast.body
		})
		contains(t, text, "not a map")
		has(t, folder, body)
	})
	t.Run("no connection", func(t *testing.T) {
		_, _, folder := world(t, body)
		servers = []string{"http://127.0.0.1:1/", "http://127.0.0.1:1/"}
		contains(t, expect(t, 1, "get", "kansai", "--to", folder), "Check the internet connection")
		has(t, folder, body)
	})
	t.Run("one of two maps fails", func(t *testing.T) {
		text, _, _, folder := get(t, 1, func(fast, home *fake) { fast.cuts, fast.dead, home.dead = []int{1 << 20, 100}, true, true }, "shikoku", "kanto")
		contains(t, text, "Not every map arrived", "Check the internet connection")
		has(t, folder, body, "kanto.map.part", "shikoku.map")
	})
}

func TestRoom(t *testing.T) {
	body := aMap(20000, 30<<20)
	fast, _, folder := world(t, body)
	room = func(string) (int64, bool) { return 60e6, true }
	contains(t, expect(t, 1, "get", "kansai", "kanto", "--to", folder), "Not enough room", "60 MB")
	if fast.sent > 0 {
		t.Error("it began although not all of them fit")
	}
	has(t, folder, body)
	expect(t, 0, "get", "kansai", "--to", folder)
	expect(t, 0, "get", "kansai", "kanto", "--to", folder) // only the missing one counts
	has(t, folder, body, "kansai.map", "kanto.map")
	os.WriteFile(filepath.Join(folder, "taiwan.map.part"), aMap(19000, 28<<20), 0o644) // of an older version: its place becomes free
	room = func(string) (int64, bool) { return 13e6, true }
	expect(t, 0, "get", "taiwan", "--to", folder)
	has(t, folder, body, "kansai.map", "kanto.map", "taiwan.map")
}

func TestPlace(t *testing.T) {
	body := aMap(20000, 1000)
	_, _, folder := world(t, body)
	a, b := t.TempDir(), t.TempDir()
	asked := 0
	plugged = func() []drive {
		if asked++; asked == 1 {
			return []drive{{a, "ONE", "FAT32", 28e9}}
		}
		return []drive{{a, "ONE", "FAT32", 28e9}, {b, "TWO", "APFS", 5e8}}
	}
	typed("", "9", "nowhere", "2") // pressed Enter after plugging in the second one
	text := expect(t, 0, "get", "kansai")
	has(t, b, body, "kansai.map")
	contains(t, text, "ONE  FAT32  28.0 GB free", "TWO  APFS  500 MB free  (the car can't read this format)", "no such number or folder", "FAT32 or exFAT")
	typed("1")
	contains(t, expect(t, 0, "get", "kansai"), "Kansai, Japan  1 MB, done", "Eject the USB drive") // 1000 bytes
	has(t, a, body, "kansai.map")
	typed(folder)
	contains(t, expect(t, 0, "get", "kansai"), "Copy them to the top folder of a USB drive")
	has(t, folder, body, "kansai.map")
	t.Chdir(folder)
	typed("3")
	expect(t, 0, "get", "kanto")
	has(t, folder, body, "kansai.map", "kanto.map")
	if !windows {
		for in, want := range map[string]string{`/Volumes/MY\ USB`: "/Volumes/MY USB", `'/Volumes/MY USB'`: "/Volumes/MY USB", "/a/b": "/a/b"} {
			if got := plain(in); got != want {
				t.Errorf("%s gives %s", in, got)
			}
		}
	}
}

// A drive that fails ends the work at once.
func TestDriveFails(t *testing.T) {
	_, _, folder := world(t, aMap(20000, 1000))
	os.Mkdir(filepath.Join(folder, "kansai.map.part"), 0o755) // no file can be written here
	text := expect(t, 1, "get", "kansai", "kanto", "--to", folder)
	contains(t, text, "could not be saved")
	if strings.Contains(text, "Kanto") {
		t.Error("went on with the next map")
	}
}

// The real thing: on this computer, and on a real drive if GEN5W_USB names one.
func TestSystem(t *testing.T) {
	if n, ok := freeSpace("."); !ok || n <= 0 {
		t.Error("free space", n, ok)
	}
	found := drives()
	t.Logf("drives: %+v, own window %v", found, ownWindow())
	usb := os.Getenv("GEN5W_USB")
	if usb == "" {
		t.Skip("no drive to test with")
	}
	file := filepath.Join(usb, "kansai.map")
	if _, err := os.Stat(file); err == nil {
		t.Fatal("only for an empty drive")
	}
	defer os.Remove(file)
	i := slices.IndexFunc(found, func(d drive) bool { return d.path == usb })
	if i < 0 || found[i].warning() != "" || found[i].free <= 0 {
		t.Fatalf("%s is not among %+v", usb, found)
	}
	body := aMap(20000, 9<<20)
	fast, _, _ := world(t, body)
	plugged = drives
	fast.cuts = []int{4 << 20}
	typed(strconv.Itoa(i + 1))
	contains(t, expect(t, 0, "get", "kansai"), "Eject the USB drive")
	if b, _ := os.ReadFile(file); !bytes.Equal(b, body) {
		t.Error("a wrong map on the drive")
	}
	room = freeSpace
	fast.body = aMap(20100, 9<<20)
	binary.BigEndian.PutUint64(fast.body[28:], uint64(found[i].free)) // larger than the drive
	contains(t, expect(t, 1, "get", "kansai", "--to", usb), "Not enough room")
}
