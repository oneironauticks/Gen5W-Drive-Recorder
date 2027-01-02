package main

import (
	"bufio"
	"errors"
	"fmt"
	"io"
	"slices"
	"strconv"
	"strings"
	"unicode/utf8"
)

var (
	in   *bufio.Reader // what the user types
	out  io.Writer
	asks bool // whether someone is there to answer
)

// stop is a message for the user that ends the work.
type stop string

func (s stop) Error() string { return string(s) }

func stopf(format string, a ...any) error { return stop(fmt.Sprintf(format, a...)) }

// answer asks and returns the typed line.
func answer(question string) (string, error) {
	if !asks {
		return "", stopf("There is nobody to ask here. Give the names of the maps and --to <folder>. %s list shows the names.", me)
	}
	fmt.Fprint(out, question)
	typed, err := in.ReadString('\n')
	if typed = strings.TrimSpace(typed); err != nil && typed == "" {
		fmt.Fprintln(out)
		if errors.Is(err, io.EOF) {
			err = stop("No more input, so this ends here.")
		}
		return "", err
	}
	return typed, nil
}

// size is the middle column of a list: how large a map is, or how many places an area has.
func (e *entry) size() string {
	switch n := len(below(e.Path)); {
	case !e.area && e.MB > roomOne:
		return group(e.MB) + " MB!"
	case !e.area:
		return group(e.MB) + " MB "
	case e.up() == "." && e.ID != "russia":
		return fmt.Sprintf("%d countries ", n)
	default:
		return fmt.Sprintf("%d regions ", n)
	}
}

// group writes 1435 as 1,435.
func group(n int) string {
	s := strconv.Itoa(n)
	for i := len(s) - 3; i > 0; i -= 3 {
		s = s[:i] + "," + s[i:]
	}
	return s
}

// show prints a list. tree moves the countries that are split a little to the right, under their continent.
func show(xs []*entry, numbered, tree bool) {
	name := func(e *entry) string {
		if tree && e.up() != "." {
			return "  " + e.Name
		}
		return e.Name
	}
	w, v := 0, 0
	for _, e := range xs {
		w, v = max(w, utf8.RuneCountInString(name(e))), max(v, len(e.size()))
	}
	for i, e := range xs {
		at := "  "
		if numbered {
			at = fmt.Sprintf("%3d) ", i+1)
		}
		fmt.Fprintf(out, "%s%-*s  %*s %s\n", at, w, name(e), v, e.size(), e.ID)
	}
	if slices.ContainsFunc(xs, func(e *entry) bool { return e.MB > roomOne }) {
		fmt.Fprintf(out, "! marks a map over %d MB. It may not fit in the car.\n", roomOne)
	}
}

// choose lets the user go in and collect maps. Typing a map adds it, typing it again takes it out, and an area opens.
// Enter ends it once something is chosen, and b goes back from inside an area. There is no way to take a whole area: it would not fit in the car.
func choose(heading string, xs, picked []*entry, first bool) (_ []*entry, done bool, err error) {
	for fresh := true; !done; {
		if fresh {
			fmt.Fprintf(out, "\n%s\n", heading)
			show(xs, true, false)
			fresh = false
		}
		enter := "Ctrl+C to quit"
		switch {
		case len(picked) > 0 && first:
			enter = "Enter when you are done"
		case len(picked) > 0:
			enter = "Enter when you are done, b to go back"
		case !first:
			enter = "Enter to go back"
		}
		if len(picked) > 0 {
			tell(picked)
		}
		if tooMuch(picked) {
			fmt.Fprintln(out, "Type a map again to take it out.")
		}
		typed, err := answer(fmt.Sprintf("Number or name (or several: 1 3). %s: ", enter))
		if err != nil {
			return nil, false, err
		}
		if typed == "" && len(picked) > 0 {
			return picked, true, nil
		}
		if !first && (typed == "" || typed == "b") {
			return picked, false, nil
		}
		took, problem := read(typed, xs)
		if problem != "" {
			fmt.Fprintln(out, problem)
			continue
		}
		for _, e := range took { // all of them, even if the user is done inside one
			if len(e) > 1 { // several maps share the name
				fresh = true
				picked, done, err = choose("Several match", e, picked, false)
			} else if e[0].area {
				fresh = true
				picked, done, err = choose(e[0].Name, below(e[0].Path), picked, false)
			} else if i := slices.Index(picked, e[0]); i >= 0 {
				picked = slices.Delete(slices.Clone(picked), i, i+1)
			} else {
				picked = append(slices.Clone(picked), e[0])
			}
			if err != nil {
				return nil, false, err
			}
		}
	}
	return picked, true, nil
}

// tell lists what is chosen so far, and whether it fits.
func tell(picked []*entry) {
	var names []string
	for _, e := range picked {
		names = append(names, e.Name)
	}
	count, fits := "1 map", "That should fit in the car."
	if len(picked) > 1 {
		count = fmt.Sprintf("%d maps", len(picked))
	}
	if tooMuch(picked) {
		fits = fmt.Sprintf("The car holds about %s MB in all, and about %d MB for a single map.", group(roomAll), roomOne)
	}
	fmt.Fprintf(out, "\nChosen: %s\n%s, %s MB. %s\n", strings.Join(names, "; "), count, group(total(picked)), fits)
}

// read turns a typed line into entries: numbers of the list, or names. Every item is one entry, or all that share the name.
// Nothing is taken if any part is wrong.
func read(typed string, xs []*entry) (took [][]*entry, problem string) {
	words := strings.FieldsFunc(typed, func(r rune) bool { return r == ',' || r == ' ' })
	if !slices.ContainsFunc(words, func(w string) bool { return strings.Trim(w, "0123456789") != "" }) {
		for _, w := range words {
			n, _ := strconv.Atoi(w)
			if n < 1 || n > len(xs) {
				took = nil
				break
			}
			took = append(took, xs[n-1:n])
		}
		if took == nil {
			problem = fmt.Sprintf("Type a number from 1 to %d, or a name.", len(xs))
		}
		return took, problem
	}
	words = nil // "new york, ohio" are two names, and so are "norway sweden"
	for part := range strings.SplitSeq(typed, ",") {
		if match(part) != nil {
			words = append(words, part)
		} else {
			words = append(words, strings.Fields(part)...)
		}
	}
	for _, w := range words {
		found := match(w)
		if found == nil {
			return nil, unknown(w)
		}
		took = append(took, found)
	}
	return took, ""
}

func unknown(word string) string { return fmt.Sprintf("No map matches %q.", word) }

// pick turns the words of a command into maps. For the name of an area, or one that several share, the user chooses there.
// If any word is wrong it stops before asking anything.
func pick(words []string) ([]*entry, error) {
	if all := match(strings.Join(words, " ")); len(all) == 1 { // get new york
		words = []string{all[0].Path}
	}
	var found [][]*entry
	for _, w := range words {
		xs := match(strings.TrimSuffix(w, ".map"))
		if xs == nil {
			return nil, stopf("%s %s list shows the names.", unknown(w), me)
		}
		found = append(found, xs)
	}
	var picked []*entry
	var err error
	asked := false
	for _, xs := range found {
		switch {
		case len(xs) > 1:
			asked = true
			picked, _, err = choose("Several match", xs, picked, true)
		case xs[0].area:
			asked = true
			picked, _, err = choose(xs[0].Name, below(xs[0].Path), picked, true)
		case !slices.Contains(picked, xs[0]):
			picked = append(picked, xs[0])
		}
		if err != nil {
			return nil, err
		}
	}
	if !asked && tooMuch(picked) {
		tell(picked)
	}
	return picked, nil
}
