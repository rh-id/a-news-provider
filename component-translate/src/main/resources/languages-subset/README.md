# Vendored language profiles (optimaize language-detector subset)

These files are the `LanguageProfile` JSON profiles of
[Optimaize language-detector](https://github.com/optimaize/language-detector),
**version 0.6** (final upstream release), license **Apache-2.0** (see
`NOTICE.optimaize` in this directory for the full license text).

## Why vendored

AGP strips resources from **dependency JARs** when packaging the APK, so
`LanguageProfileReader.readBuiltIn(...)` cannot find profiles inside the
`com.optimaize.languagedetector:language-detector` artifact at runtime. A
library module's own `src/main/resources` ARE packaged, so the profiles the
translator actually needs are vendored here. An instrumented test
(`OptimaizeLanguageDetectorDeviceTest`) guards this: it loads the detector
on-device and fails if resource resolution ever breaks.

## Which files, and why this subset

The subset is the intersection of:

- the union of all source/target languages in the bundled Mozilla model
  registry (`../bergamot/models.json`, snapshot 2026-12-07, 118 pairs,
  61 languages), and
- the 71 profiles shipped by language-detector 0.6.

= **53 files**:
`af ar be bg bn ca cs da de el en es et eu fa fi fr gl gu he hi hr hu id is it
ja kn ko lt lv ml mr ms nl no pl pt ro ru sk sl sq sr sv ta te th tl tr uk ur vi`

Registry languages with NO optimaize profile (detector cannot identify them;
pairs remain reachable via explicit source locale): `az bs hbs nb nn ug zh
zh_hant`. Of these, `no` detection maps to `nb` (see
`TranslationLocales.fromDetectorCode` — optimaize's `no` profile is
Bokmål-dominant) and optimaize's `zh-CN`/`zh-TW` map to registry `zh` /
`zh_hant`.

## Regeneration

`component-translate/tools/extract-optimaize-profiles.sh` re-downloads the
0.6 jar from Maven Central and re-copies this exact subset.
