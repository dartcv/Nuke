import apache from "./Apache-2.0.txt?raw";
import gpl from "./GPL-3.0.txt?raw";
import lgpl from "./LGPL-3.0.txt?raw";
import react from "../../node_modules/react/LICENSE?raw";

/** The MIT License without its copyright line, as React's file has it. */
const mit = react.slice(react.indexOf("Permission is hereby"));

const zlib = `This software is provided 'as-is', without any express or implied warranty. In no event will the authors be held liable for any damages arising from the use of this software.

Permission is granted to anyone to use this software for any purpose, including commercial applications, and to alter it and redistribute it freely, subject to the following restrictions:

1. The origin of this software must not be misrepresented; you must not claim that you wrote the original software. If you use this software in a product, an acknowledgment in the product documentation would be appreciated but is not required.

2. Altered source versions must be plainly marked as such, and must not be misrepresented as being the original software.

3. This notice may not be removed or altered from any source distribution.`;

const bsd2 = `Redistribution and use in source and binary forms, with or without modification, are permitted providing that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.

2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE AUTHOR \`\`AS IS'' AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.`;

const bsd3 = `Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:

* Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.

* Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.

* Neither the name of Google LLC nor the names of its contributors may be used to endorse or promote products derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.`;

const zeroBsd = `Permission to use, copy, modify, and/or distribute this software for any purpose with or without fee is hereby granted.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.`;

const llvm = `LLVM Exceptions to the Apache 2.0 License

As an exception, if, as a result of your compiling your source code, portions of this Software are embedded into an Object form of such source code, you may redistribute such embedded portions in such Object form without complying with the conditions of Sections 4(a), 4(b) and 4(d) of the License.

In addition, if you combine or link compiled forms of this Software with software that is licensed under the GPLv2 ("Combined Software") and if a court of competent jurisdiction determines that the patent provision (Section 3), the indemnity provision (Section 9) or other Section of the License conflicts with the conditions of the GPLv2, you may retroactively and prospectively choose to deem waived or otherwise exclude such Section(s) of the License, but only in their entirety and only with respect to the Combined Software.`;

/** By SPDX identifier. The LGPL adds to the GPL, so it comes with it. */
const TEXTS = {
  "MIT": mit, "Apache-2.0": apache, "LGPL-3.0": `${lgpl}\n\n${gpl}`, "Zlib": zlib, "BSD-2-Clause": bsd2, "BSD-3-Clause": bsd3, "0BSD": zeroBsd,
  "Apache-2.0 WITH LLVM-exception": `${apache}\n\n${llvm}`,
};

export interface Component {
  name: string;
  license: keyof typeof TEXTS;
  /** Who holds the copyright, as the component states it. */
  by: string;
  url: string;
}

/** Third-party code in the module's package, by the part it is in. licenses.test.ts compares it with the dependencies. */
export const COMPONENTS: { part: "page" | "module" | "native"; items: Component[] }[] = [
  { part: "page", items: [
    { name: "React, React DOM, Scheduler", license: "MIT", by: "Copyright (c) Meta Platforms, Inc. and affiliates.", url: "https://github.com/facebook/react" },
    { name: "NukeUI", license: "MIT", by: "Copyright (c) 2026 dartcv", url: "https://github.com/dartcv/Nuke" },
    { name: "Phosphor Icons", license: "MIT", by: "Copyright (c) 2023 Phosphor Icons", url: "https://github.com/phosphor-icons/core" },
  ] },
  { part: "module", items: [
    { name: "Kotlin", license: "Apache-2.0", by: "Copyright JetBrains s.r.o. and Kotlin Programming Language contributors", url: "https://github.com/JetBrains/kotlin" },
    { name: "DexKit", license: "Apache-2.0", by: "Copyright (C) LuckyPray", url: "https://github.com/LuckyPray/DexKit" },
    { name: "FlatBuffers", license: "Apache-2.0", by: "Copyright 2014 Google Inc. All rights reserved.", url: "https://github.com/google/flatbuffers" },
    { name: "libxposed service", license: "Apache-2.0", by: "libxposed", url: "https://github.com/libxposed/service" },
  ] },
  { part: "native", items: [
    { name: "LSPlant", license: "LGPL-3.0", by: "Copyright (C) 2022 LSPosed", url: "https://github.com/LSPosed/LSPlant" },
    { name: "DexBuilder", license: "LGPL-3.0", by: "Copyright (C) 2022 LSPosed\nCopyright (C) 2018 The Android Open Source Project", url: "https://github.com/LSPosed/DexBuilder" },
    { name: "DexKit Core", license: "LGPL-3.0", by: "Copyright (C) LuckyPray", url: "https://github.com/LuckyPray/DexKit/tree/master/Core" },
    { name: "slicer", license: "Apache-2.0", by: "Copyright (C) 2017 The Android Open Source Project", url: "https://android.googlesource.com/platform/tools/dexter" },
    { name: "ThreadPool", license: "Zlib", by: "Copyright (c) 2012 Jakob Progsch, Václav Zeman\nModified by teble at LuckyPray, 2022", url: "https://github.com/progschj/ThreadPool" },
    { name: "linux-syscall-support", license: "BSD-3-Clause", by: "Copyright 2005-2011 Google LLC", url: "https://chromium.googlesource.com/linux-syscall-support" },
    { name: "parallel-hashmap", license: "Apache-2.0", by: "Copyright (c) 2019, Gregory Popovitch\nCopyright 2018 The Abseil Authors", url: "https://github.com/greg7mdp/parallel-hashmap" },
    { name: "Dobby", license: "Apache-2.0", by: "jmpews", url: "https://github.com/jmpews/Dobby" },
    { name: "TinySTL", license: "BSD-2-Clause", by: "Copyright 2012-2018 Matthew Endsley. All rights reserved.", url: "https://github.com/mendsley/tinystl" },
    { name: "xDL", license: "MIT", by: "Copyright (c) 2020-2024 HexHacking Team", url: "https://github.com/hexhacking/xDL" },
    { name: "Zygisk API", license: "0BSD", by: "Copyright 2022-2023 John \"topjohnwu\" Wu", url: "https://github.com/topjohnwu/zygisk-module-sample" },
    { name: "Rust core, alloc", license: "MIT", by: "Copyright (c) The Rust Project Contributors", url: "https://github.com/rust-lang/rust" },
    { name: "jni-sys", license: "MIT", by: "Copyright (c) 2015 The rust-jni-sys Developers", url: "https://github.com/jni-rs/jni-sys" },
    { name: "libc", license: "MIT", by: "Copyright (c) The Rust Project Developers", url: "https://github.com/rust-lang/libc" },
    { name: "libc++, compiler-rt", license: "Apache-2.0 WITH LLVM-exception", by: "Copyright (c) 2009-2019 by the contributors listed in CREDITS.TXT of LLVM", url: "https://github.com/llvm/llvm-project" },
  ] },
];

/** Without the line breaks that the files have at 80 columns, which are too many for a phone. Centred headings keep theirs. */
export function reflow(text: string): string {
  return text.trimEnd().replace(/^\s*\n/, "").split(/\n\s*\n/).map((paragraph) => {
    const lines = paragraph.split("\n");
    return lines.map((line) => line.trim()).join(lines.every((line) => /^ {10}/.test(line)) ? "\n" : " ");
  }).join("\n\n");
}

export const licenseText = (component: Component) => reflow(TEXTS[component.license]);
