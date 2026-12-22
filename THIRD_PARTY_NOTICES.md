# Third-party notices

This project is an unofficial derivative of [Moonlight Android](https://github.com/moonlight-stream/moonlight-android). Moonlight Android and the `moonlight-common-c` submodule are distributed under GNU GPL version 3; retain the root `LICENSE.txt` and the upstream copyright notices.

The upstream Android source also includes these prebuilt native dependencies:

- **OpenSSL** (`app/src/main/jni/moonlight-core/openssl`): Apache License 2.0. The bundled header identifies OpenSSL 4.0.2. See the [OpenSSL license](https://www.openssl.org/source/license.html).
- **Opus** (`app/src/main/jni/moonlight-core/opus`): BSD-style license with a royalty-free patent license. See the [Opus license and patent terms](https://opus-codec.org/license/).
- **ENet** and **NanoRS**: their respective license files are retained in the recursively fetched `moonlight-common-c` submodule.

Other Java libraries are declared by their original Maven coordinates in `app/build.gradle`; their upstream license and copyright notices remain with those dependencies. No DSX binaries or private DSX interfaces are included.
