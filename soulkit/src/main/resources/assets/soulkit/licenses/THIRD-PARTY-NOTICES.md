# Third-party notices

SoulKit is distributed under the MIT License (`LICENSE_soulkit` in the root of this jar). This file carries
the notices that the licenses of the things SoulKit bundles or adapts ask for. The SIL OFL texts of the
fonts are in `assets/soulkit/fonts/`.

## Bundled or adapted

### Odin — BSD-3-Clause
https://github.com/odtheking/Odin. `assets/soulkit/shaders/core/round_rect.fsh` and `round_rect.vsh` are
adapted from Odin's rounded-rectangle shader (through the legacy Soul mod); `panel.fsh` uses the same
rounded-box distance function.

```
BSD 3-Clause License

Copyright (c) 2025, odtheking

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this
   list of conditions and the following disclaimer.

2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

3. Neither the name of the copyright holder nor the names of its
   contributors may be used to endorse or promote products derived from
   this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

### msdf-atlas-gen — MIT
https://github.com/Chlumsky/msdf-atlas-gen, Copyright (c) 2020 - 2026 Viktor Chlumsky. Generated the font
atlases (`assets/soulkit/msdf/`, `assets/soulkit/textures/font/`); the text shader (`msdf_text.fsh`) uses
its median-of-three reconstruction.

```
MIT License

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

### Fonts — SIL OFL 1.1
Inter (Copyright (c) 2016 The Inter Project Authors), Nunito (Copyright 2014 The Nunito Project Authors) and
Baloo 2 (Copyright 2019 The Baloo 2 Project Authors). The MSDF atlases under `assets/soulkit/msdf/` and
`assets/soulkit/textures/font/` are generated from them; the OFL texts are `assets/soulkit/fonts/OFL-*.txt`.
The Nunito and Baloo 2 TTFs are included as well.

## References, nothing copied

SkyHanni, https://github.com/hannibal002/SkyHanni (LGPL-2.1): the screen-space chroma field
(`color/Chroma`: a diagonal rainbow moving down-right, `(x + y) / size - time`) follows SkyHanni's chroma
shader as a reference. No shader code was copied; SoulKit's palette and its per-vertex hue parameter are
its own.

## Required at runtime, not bundled

Fabric Loader, Fabric API and Fabric Language Kotlin (with kotlinx.serialization): Apache-2.0, installed
by the player.
