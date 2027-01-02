# Third-party notices

Gen5W Drive Recorder's own code is under the [MIT License](LICENSE). It uses the libraries, font and data below, and each of them keeps its own license. The app includes this list and the full license texts. To read them in the car, press "Open-source licenses" on the Map screen.

## Libraries in the app
| Library | Version | License | Source |
|---|---|---|---|
| VTM (`vtm`, `vtm-android` and its native library) | 0.16.0 | [LGPL 3.0](licenses/LGPL-3.0.txt) | [mapsforge/vtm](https://github.com/mapsforge/vtm/tree/0.16.0) |
| Mapsforge (`mapsforge-core`, `-map`, `-map-reader`, `-map-android`) | 0.16.0 | [LGPL 3.0](licenses/LGPL-3.0.txt) | [mapsforge/mapsforge](https://github.com/mapsforge/mapsforge/tree/0.16.0) |
| AndroidSVG | 1.4 | [Apache 2.0](licenses/Apache-2.0.txt) | [BigBadaboom/androidsvg](https://github.com/BigBadaboom/androidsvg) |
| SLF4J API | 1.7.30 | [MIT](#slf4j) | [qos-ch/slf4j](https://github.com/qos-ch/slf4j/tree/v_1.7.30) |
| kXML 2 | 2.3.0 | [MIT-style](#kxml-2) | [stefanhaustein/kxml2](https://github.com/stefanhaustein/kxml2) |
| XmlPull API (part of kXML 2) | | Public domain | [stefanhaustein/kxml2](https://github.com/stefanhaustein/kxml2) |

### VTM and Mapsforge
This app uses VTM and Mapsforge, which are covered by the GNU Lesser General Public License, version 3. That license adds permissions to the [GNU General Public License, version 3](licenses/GPL-3.0.txt), so both texts are included.

The libraries are not modified. The files in `native/libs` are the ones published on Maven Central, and their source code is at the links above. To use a different version of VTM, replace those files and build the app again. For Mapsforge, change the version in `native/app/build.gradle`.

Both projects waive the conditions in sections 4(d) and 4(e) of the LGPL.

Copyright: VTM and Mapsforge contributors, including Hannes Janetzek, devemux86, Gustl22, Longri, Ludwig M Brinckmann and mapsforge.org.

### AndroidSVG
Copyright 2013-2018 Paul LeBeau, Cave Rock Software Ltd.

## Code inside VTM
VTM contains code from other projects:

| Project | License | Copyright |
|---|---|---|
| Android Open Source Project | [Apache 2.0](licenses/Apache-2.0.txt) | 2006-2017 The Android Open Source Project |
| libGDX | [Apache 2.0](licenses/Apache-2.0.txt) | 2011-2014 Mario Zechner, Nathan Sweet and the libGDX authors |
| osmdroid | [Apache 2.0](licenses/Apache-2.0.txt) | 2012 osmdroid authors: Nicolas Gramlich, Theodore Hong, Fred Eisele, Viesturs Zarins, Martin Pearman |
| Apache Harmony | [Apache 2.0](licenses/Apache-2.0.txt) | 2006 The Apache Software Foundation |
| [libtess2](https://github.com/memononen/libtess2) | [SGI Free Software License B 2.0](#libtess2) | 1991-2000 Silicon Graphics, Inc. |
| Freetype GL | [BSD 2-Clause](#freetype-gl) | 2011, 2012 Nicolas P. Rougier |
| [jQuery Easing](https://github.com/danro/jquery-easing) | [BSD 3-Clause](#jquery-easing) | 2008 George McGinley Smith |

## Font
The app's font, Gen5W Drive Sans, is a modified version of [Pretendard](https://github.com/orioncactus/pretendard) 1.309. It has fewer characters, its digits all have the same width, and its layout features are removed. It is under the [SIL Open Font License 1.1](native/app/src/main/assets/fonts/OFL.txt).

Copyright (c) 2021, Kil Hyung-jin. Pretendard is built from Inter by Rasmus Andersson, Noto Sans CJK (Source Han Sans) by Sandoll Communications and Adobe, and M PLUS 1p by Coji Morishita.

## Map data
- The maps the app shows and downloads are made by [Mapsforge](https://download.mapsforge.org/) from OpenStreetMap data.
- The region borders in `android/app/src/main/assets/map` (`borders.bin`, and the areas in `regions.json`) come from [Geofabrik](https://download.geofabrik.de/), which makes them from OpenStreetMap data. These two files, and the copy of `regions.json` in `gen5w-maps`, are available under the same license as that data, not under the MIT License.

© [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), [Open Database License (ODbL) 1.0](https://opendatacommons.org/licenses/odbl/1-0/)

## In this repository only
The Gradle wrapper in `native/gradle/wrapper`, `native/gradlew` and `native/gradlew.bat` is under the [Apache License 2.0](licenses/Apache-2.0.txt). Copyright 2015 the original authors. It is used for building and is not part of the app.

`gen5w-maps`, the program that downloads maps to a computer, is not part of the app either. It is written in [Go](https://go.dev), and its release files contain Go's standard library and runtime. Copyright 2009 The Go Authors, BSD 3-Clause License. The text is in the `LICENSE.txt` that comes with the program.

## License texts
The LGPL, GPL and Apache texts are in the [licenses](licenses) folder. The shorter ones follow.

### SLF4J
```
Copyright (c) 2004-2007 QOS.ch
All rights reserved.

Permission is hereby granted, free of charge, to any person obtaining
a copy of this software and associated documentation files (the
"Software"), to deal in the Software without restriction, including
without limitation the rights to use, copy, modify, merge, publish,
distribute, sublicense, and/or sell copies of the Software, and to
permit persons to whom the Software is furnished to do so, subject to
the following conditions:

The above copyright notice and this permission notice shall be
included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE
LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION
OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION
WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
```

### kXML 2
```
Copyright (c) 2002,2003, Stefan Haustein, Oberhausen, Rhld., Germany

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or
sell copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS
IN THE SOFTWARE.
```

### libtess2
```
SGI FREE SOFTWARE LICENSE B (Version 2.0, Sept. 18, 2008)
Copyright (C) 1991-2000 Silicon Graphics, Inc. All Rights Reserved.

Permission is hereby granted, free of charge, to any person obtaining a
copy of this software and associated documentation files (the "Software"),
to deal in the Software without restriction, including without limitation
the rights to use, copy, modify, merge, publish, distribute, sublicense,
and/or sell copies of the Software, and to permit persons to whom the
Software is furnished to do so, subject to the following conditions:

The above copyright notice including the dates of first publication and
either this permission notice or a reference to
http://oss.sgi.com/projects/FreeB/
shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS
OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL
SILICON GRAPHICS, INC. BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF
OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

Except as contained in this notice, the name of Silicon Graphics, Inc.
shall not be used in advertising or otherwise to promote the sale, use or
other dealings in this Software without prior written authorization from
Silicon Graphics, Inc.
```

### Freetype GL
```
Copyright 2011,2012 Nicolas P. Rougier. All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

 1. Redistributions of source code must retain the above copyright notice,
    this list of conditions and the following disclaimer.

 2. Redistributions in binary form must reproduce the above copyright
    notice, this list of conditions and the following disclaimer in the
    documentation and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY NICOLAS P. ROUGIER ''AS IS'' AND ANY EXPRESS OR
IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO
EVENT SHALL NICOLAS P. ROUGIER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT,
INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
(INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF
THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

The views and conclusions contained in the software and documentation are
those of the authors and should not be interpreted as representing official
policies, either expressed or implied, of Nicolas P. Rougier.
```

### jQuery Easing
```
Copyright © 2008 George McGinley Smith
All rights reserved.

Redistribution and use in source and binary forms, with or without modification,
are permitted provided that the following conditions are met:

Redistributions of source code must retain the above copyright notice, this list of
conditions and the following disclaimer.
Redistributions in binary form must reproduce the above copyright notice, this list
of conditions and the following disclaimer in the documentation and/or other materials
provided with the distribution.

Neither the name of the author nor the names of contributors may be used to endorse
or promote products derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY
EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE
COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE
GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED
AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED
OF THE POSSIBILITY OF SUCH DAMAGE.
```
