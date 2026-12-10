# Codec table: BLE frame ↔ meaning (MeshCoreChess only)

Rows this client needs that are not in MeshMac's table. Same format and vocabulary as `frames.md`, checked by the
same runner in the direction the client uses them. Other apps are never changed from this project: if MeshMac ever
needs one of these frames, the row can be added there and moved to `frames.md`.

Rows use **fictional data** (the keys of `frames.md`). Layouts are cited from the firmware: `MyMesh.cpp` =
`examples/companion_radio/MyMesh.cpp`, at tag companion-v1.18.0 and unchanged at commit 0ec90837 unless stated.

| case | direction | hex | meaning | source | confirmed |
|---|---|---|---|---|---|
| RESET_PATH for Giulia | app→radio | 0d 6a 00 02 01 02 03 04 05 06 07 08 09 0a 0b 0c 0d 0e 0f 10 11 12 13 14 15 16 17 18 19 1a 1b 1c 1d | reset_path  key=6a00020102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d | MyMesh.cpp:1317-1324 at v1.18.0, 1308-1313 at 0ec90837 (reply OK, or error 2 if the contact is unknown) | — |
