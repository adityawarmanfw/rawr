# native/craw

The `.CRAW` lossless RAW codec and container, vendored under Apache-2.0 (`LICENSE`, `NOTICE`).

| Directory | Upstream | Commit |
| --- | --- | --- |
| `encoder/` | CinematicRAWStudio-Encoder | `cfed0e5b62f1ef88950ad8aa5de366503b25fbed` |
| `decoder/` | CinematicRAWStudio-Decoder | `da9631c064b172ef1952e746fd721ed48ad3ebf8` |

The app links the encoder; host tools link the decoder. Only the sources needed for that are copied.

Local change: `craw::Writer` has a second constructor that takes an open `std::FILE*`
(`encoder/include/craw/Writer.h`, `encoder/src/Writer.cpp`), for Android content-provider
descriptors, which have no path.
