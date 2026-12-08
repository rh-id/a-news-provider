# bergamot-translator Android patches

Target: mozilla/bergamot-translator **v0.4.4** (final HEAD of the archived
repo; marian-dev @ 199201e, intgemm @ f1f59bb, ssplit-cpp @ 49fde6d).

These patches are applied by `../build-android.sh` (idempotently — a patch
already applied is detected via reverse-check and skipped). They formalize
the fixes proven during the spike phase (0002 is the cumulative marian-dev
diff, consolidating the spike's 0002+0002b into one patch).

| Patch | Repo | Purpose |
|-------|------|---------|
| 0001 | bergamot-translator (root) | Adds optional `jni-smoke/` hook (JNI bridge target `bergamot_jni`, `-DCOMPILE_JNI_SMOKE=on`, guarded against recursion). The bridge sources are copied in by build-android.sh from `../jni/`. |
| 0002 | 3rd_party/marian-dev | (a) CMakeLists: on `ANDROID` drop `-march=native -msse* -m64` host/x86 arch flags (NDK toolchain supplies ABI flags). (b) `sse_mathfun.h` (both include sites): vendored `sse2neon.h` instead of `<xmmintrin.h>`/`<emmintrin.h>` on ARM. (c) `common/types.h` + `tensors/cpu/integer_common.h`: same treatment for `<immintrin.h>` and the SSE header block. (d) `common/logging.cpp`: bionic `struct sigaction` member order differs — memset instead of `{ {0} }` (`-Werror=braced-scalar-init`). (e) pathie-cpp: no iconv/nl_langinfo on bionic — filesystem encoding assumed UTF-8 (Android FS is always UTF-8); `glob()` stubbed (bionic API < 28; marian never calls it). |
| 0003 | 3rd_party/marian-dev/src/3rd_party/intgemm | arm64 support: sse2neon include (with diagnostic pragmas — intgemm builds `-Wall -Wextra -pedantic -Werror`), no-op `target("sse2")` attributes on ARM, `RealCPUID()` reports SSSE3 like the WASM build. |
| 0004 | 3rd_party/ssplit-cpp | `FindPCRE2.cmake`: propagate `-G <generator>`, `CMAKE_MAKE_PROGRAM`, `ANDROID_ABI`, `ANDROID_PLATFORM` into the nested PCRE2 configure (without them the nested CMake falls back to nmake on Windows / armeabi-v7a@19 in the NDK toolchain). |
| 0005 | 3rd_party/marian-dev/src/3rd_party/intgemm | armeabi-v7a support: on 32-bit ARM sse2neon maps `__m128d` onto `float32x4_t` — the same NEON type as `__m128` (`__m128i` stays `int64x2_t`) — so the third `RUN_CALLBACKS_PIPELINE_IMPL(vd)` instantiation in `callbacks/implementations.inl` redeclares the members already declared by the `vf` expansion (clang: "class member cannot be redeclared"). No intgemm callback returns a double vector, so the `vd` `run_callbacks` overloads have no callers; 0005 instantiates them only where `__m128d` is a distinct type (`!defined(__ARM_NEON) || defined(__aarch64__)` — i.e. all x86 and arm64; identical preprocessor output there). |

Plus (not a patch): `sse2neon.h` (MIT, https://github.com/DLTcollab/sse2neon)
downloaded by build-android.sh into `marian-dev/src/3rd_party/`.

## armeabi-v7a status

arm64-v8a and x86_64 are required ABIs and build. armeabi-v7a is attempted
best-effort (`-DANDROID_ARM_NEON=on`) and BUILDS with patches 0001-0005
(0005 drops the `vd` callback-pipeline overloads on 32-bit ARM, see the
table above — no callback returns doubles, so nothing calls them). Validated
compile+link+disassembly only: no ARM
emulator exists (32-bit x86 images cannot load ARM `.so`), so a real v7a
device smoke test is still required before shipping the ABI. Without a v7a
`.so` in the APK, v7a devices degrade gracefully (`System.loadLibrary` fails,
`NativeBergamot.NATIVE_LIBRARY_AVAILABLE` is false).

Spike evidence (NDK 25.2.9519653, compile+link only — no ARM emulator
exists for runtime validation):

- v7a `.so`: ELF32 / Machine ARM / soft-float EABI5, 16,648,292 bytes,
  exports `Java_m_co_rh_id_a_1news_1provider_component_translate_NativeBergamot_{openModel,translate,closeModel}`.
- `llvm-objdump` of `SSSE3::Kernels8::Multiply<UnquantizeAndWrite>` in the
  v7a `.so` shows real NEON codegen (`vmul.i16` x32, `vqadd.s16` x24,
  `vld1.8`/`vld1.64`/`vst1.64`, `vpadd.i32`, `vtrn.32`, `vmovl.s16`) —
  sse2neon lowering, not scalar fallback.
- Regression gate (full script run with 0001-0005): arm64-v8a
  20,891,512 bytes and x86_64 20,662,992 bytes — byte-identical sizes to
  the pre-0005 builds; the arm64 kernel disassembly is the unchanged NEON
  counterpart (`mul`/`sqadd`/`sshll`/`uzp1`/`addp`).

## License notes

bergamot-translator MPL-2.0, marian-dev MIT, intgemm (bergamot fork) custom
permissive (see intgemm/LICENSE), ssplit MIT, sentencepiece Apache-2.0,
pathie-cpp BSD-style, sse2neon MIT — all vendorable with notices.
