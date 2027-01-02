package main

import (
	_ "embed"
	"encoding/json"
	"path"
	"slices"
	"strings"
)

// The same two files as in the app (android/app/src/main/assets/map). Go packs only files of its own folder, so these are copies. A test compares them.
//
//go:embed regions.json
var regionsJSON []byte

//go:embed areas.json
var areasJSON []byte

// An entry of the list: a map, or an area with maps below it (a continent, or a country that is split into states).
type entry struct {
	ID   string `json:"id"`   // the name to type: kansai, japan
	Name string `json:"en"`   // Kansai, Japan
	Path string `json:"path"` // as on the server: asia/japan/kansai.map, asia/japan
	MB   int    `json:"mb"`
	area bool
}

var allMaps, allAreas []*entry

func init() {
	if err := json.Unmarshal(regionsJSON, &allMaps); err != nil {
		panic(err)
	}
	if err := json.Unmarshal(areasJSON, &allAreas); err != nil {
		panic(err)
	}
	for _, a := range allAreas {
		a.ID, a.area = path.Base(a.Path), true
	}
}

// Estimates in MB for the car: all maps together, and a single one. How much really fits depends on what else is installed.
const roomAll, roomOne = 1000, 700

func (e *entry) up() string { return path.Dir(e.Path) } // the area it is in, "." for a continent

// below lists what is right below an area: maps, and countries that are split into states. "." gives the continents.
func below(area string) []*entry {
	var xs []*entry
	for _, e := range slices.Concat(allMaps, allAreas) {
		if e.up() == area {
			xs = append(xs, e)
		}
	}
	if area != "." { // the continents stay in the order of the file
		slices.SortFunc(xs, func(a, b *entry) int { return strings.Compare(a.Name, b.Name) })
	}
	return xs
}

// norm makes "New York", "new-york" and "NEW  YORK" the same.
func norm(s string) string {
	return strings.Join(strings.Fields(strings.ToLower(strings.ReplaceAll(s, "-", " "))), "-")
}

// names are the words that mean this entry: Kansai, Japan is also Kansai, kansai and asia/japan/kansai.
func (e *entry) names() []string {
	short := e.Name
	if i := strings.LastIndex(short, ", "); i > 0 {
		short = short[:i]
	}
	return []string{norm(e.ID), norm(strings.TrimSuffix(e.Path, ".map")), norm(e.Name), norm(short)}
}

// match finds what a typed word means: the map with that name, else the area with that name, else everything that contains the word.
// Two come back if a country and a state share a name, like georgia.
func match(word string) []*entry {
	w := norm(word)
	pick := func(from []*entry, fits func(string) bool) []*entry {
		var xs []*entry
		for _, e := range from {
			if slices.ContainsFunc(e.names(), fits) {
				xs = append(xs, e)
			}
		}
		return xs
	}
	same := func(name string) bool { return name == w }
	if xs := pick(allMaps, same); xs != nil {
		return xs
	}
	if xs := pick(allAreas, same); xs != nil {
		return xs
	}
	if len(w) < 2 { // a single mistyped letter would match half the world
		return nil
	}
	return pick(slices.Concat(allAreas, allMaps), func(name string) bool { return strings.Contains(path.Base(name), w) })
}

func total(xs []*entry) int {
	mb := 0
	for _, e := range xs {
		mb += e.MB
	}
	return mb
}

// tooMuch says whether the maps are more than what fits in a car.
func tooMuch(xs []*entry) bool {
	return total(xs) > roomAll || slices.ContainsFunc(xs, func(e *entry) bool { return e.MB > roomOne })
}
