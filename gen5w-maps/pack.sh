#!/bin/bash
# Makes the files of a release in dist/: one archive for Windows, one for every Mac and two for Linux. Needs Go, and a Mac for lipo and codesign.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p dist/windows dist/macos dist/linux-x64 dist/linux-arm64
build() { CGO_ENABLED=0 GOOS=$1 GOARCH=$2 go build -trimpath -ldflags "-s -w" -o "dist/$3" .; }
build windows amd64 windows/gen5w-maps.exe
build linux amd64 linux-x64/gen5w-maps
build linux arm64 linux-arm64/gen5w-maps
build darwin arm64 arm64
build darwin amd64 amd64
lipo -create -output dist/macos/gen5w-maps dist/arm64 dist/amd64
codesign --force --sign - dist/macos/gen5w-maps

{
	printf 'gen5w-maps is part of Gen5W Drive Recorder.\n\n'
	cat ../LICENSE
	printf '\n\nIt contains the standard library and the runtime of Go (%s), which have this license:\n\n' "$(go env GOVERSION)"
	cat "$(go env GOROOT)/LICENSE"
	printf '\n\nThe list of maps in it has areas that Geofabrik made from OpenStreetMap data. (c) OpenStreetMap contributors, Open Database License (ODbL) 1.0: https://opendatacommons.org/licenses/odbl/1-0/\n'
} > dist/LICENSE.txt
for d in windows macos linux-x64 linux-arm64; do cp dist/LICENSE.txt dist/$d/; done

(cd dist/windows && zip -qX ../gen5w-maps-windows.zip gen5w-maps.exe LICENSE.txt)
for d in macos linux-x64 linux-arm64; do
	COPYFILE_DISABLE=1 tar -czf dist/gen5w-maps-$d.tar.gz --uid 0 --gid 0 --uname root --gname root -C dist/$d gen5w-maps LICENSE.txt
done
ls -l dist/*.zip dist/*.gz
