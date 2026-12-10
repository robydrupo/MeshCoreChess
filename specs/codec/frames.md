# Codec table: BLE frame ↔ meaning (pinned subset of MeshMac)

Rows copied **unchanged** from `MeshMac/Specs/codec/frames.md`, only for the frames this client uses.
`FramesTablePinTest` checks that every row below is still identical to a row there; change a row in MeshMac first
(with the owner's OK), then copy it here.

Each row is a stateless test case. In MeshMac the runner decodes `hex`, compares the result with `meaning`, then
re-encodes it. This project's runner checks each row in the direction the client uses it: an app→radio row is
encoded from its `meaning` and must give `hex`; a radio→app row is decoded from `hex` and must give `meaning`. Rows
of frames the client does not use are reported as skipped.

Rows use **fictional data**. Layouts come from the official spec (https://docs.meshcore.io/companion_protocol/)
or the companion firmware v1.18.0 (`MyMesh.cpp` = `examples/companion_radio/MyMesh.cpp`), cited in `source`; the
frames used here have the same layout at commit 0ec90837 (v1.19.0). `confirmed` names the MeshMac verification log
where a real frame of that type decoded correctly, or `—`.

`meaning` vocabulary: the frame name, then fields separated by two spaces. Strings are quoted, binary values
are lowercase hex, `ack` values are hex `0x…`, latitude/longitude are degrees with 6 decimals.
`path`: `unknown` (no known path), `direct` (message arrived direct) or `<n> hops, <s>-byte hash`.

| case | direction | hex | meaning | source | confirmed |
|---|---|---|---|---|---|
| APP_START, spec example | app→radio | 01 00 00 00 00 00 00 00 6d 63 63 6c 69 | app_start  app="mccli" | spec: APP_START example | 2026-12-01-verify.log |
| DEVICE_QUERY, spec example | app→radio | 16 03 | device_query  app_version=3 | spec: DEVICE_QUERY example | 2026-12-01-verify.log |
| GET_CONTACTS | app→radio | 04 | get_contacts | MyMesh.cpp:1238 | 2026-12-01-verify.log |
| SYNC_NEXT_MESSAGE | app→radio | 0a | sync_next_message | spec: GET_MESSAGE; MyMesh.cpp:1415 | — |
| SEND_TXT_MSG to Giulia | app→radio | 02 00 00 00 b9 55 69 6a 00 02 01 02 03 68 65 6c 6c 6f 20 66 72 6f 6d 20 74 68 65 20 6d 65 73 68 | send_text  to=6a0002010203  type=plain  attempt=0  timestamp=1767225600  "hello from the mesh" | MyMesh.cpp:1132 | — |
| GET_DEVICE_TIME | app→radio | 05 | get_device_time | MyMesh.cpp:1281 | — |
| OK | radio→app | 00 | ok | MyMesh.cpp:153 | — |
| ERROR not found | radio→app | 01 02 | error  code=2 | MyMesh.cpp:158; spec: error codes | — |
| SELF_INFO | radio→app | 05 01 0a 16 a1 b2 c3 01 02 03 04 05 06 07 08 09 0a 0b 0c 0d 0e 0f 10 11 12 13 14 15 16 17 18 19 1a 1b 1c 1d 00 00 00 00 00 00 00 00 00 00 00 00 77 44 0d 00 24 f4 00 00 08 08 4d 65 73 68 43 6f 72 65 2d 42 61 73 65 | self_info  name="MeshCore-Base"  type=chat  key=a1b2c30102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d  tx_power=10  max_tx_power=22  lat=0.000000  lon=0.000000  multi_acks=0  advert_loc_policy=0  telemetry=0x00  manual_add=0  freq_khz=869495  bw_hz=62500  sf=8  cr=8 | spec: SELF_INFO; MyMesh.cpp:1084 | 2026-12-01-verify.log |
| DEVICE_INFO | radio→app | 0d 0e af 28 40 e2 01 00 31 35 2d 4f 63 74 2d 32 30 32 36 00 48 65 6c 74 65 63 20 56 34 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 76 31 2e 31 38 2e 30 00 00 00 00 00 00 00 00 00 00 00 00 00 00 01 | device_info  firmware=14  max_contacts=350  max_channels=40  ble_pin=123456  build="15-Oct-2026"  model="Heltec V4"  version="v1.18.0"  repeat=0  path_hash_mode=1 | spec: DEVICE_INFO; MyMesh.cpp:1056 | 2026-12-01-verify.log |
| CONTACTS_START | radio→app | 02 02 00 00 00 | contacts_start  total=2 | MyMesh.cpp:1247 | 2026-12-01-verify.log |
| CONTACT Rocca, direct neighbour | radio→app | 03 5a 00 01 01 02 03 04 05 06 07 08 09 0a 0b 0c 0d 0e 0f 10 11 12 13 14 15 16 17 18 19 1a 1b 1c 1d 02 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 52 6f 63 63 61 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 b9 55 69 a0 37 a0 00 00 2d 31 01 01 b9 55 69 | contact  name="Rocca"  type=repeater  key=5a00010102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d  flags=0  path=0 hops, 1-byte hash  route=-  last_advert=1767225600  lat=10.500000  lon=20.000000  lastmod=1767225601 | MyMesh.cpp:171 (writeContactRespFrame) | 2026-12-01-verify.log |
| CONTACT Giulia, 2 hops | radio→app | 03 6a 00 02 01 02 03 04 05 06 07 08 09 0a 0b 0c 0d 0e 0f 10 11 12 13 14 15 16 17 18 19 1a 1b 1c 1d 01 00 02 aa bb 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 47 69 75 6c 69 61 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 b9 55 69 00 00 00 00 00 00 00 00 01 b9 55 69 | contact  name="Giulia"  type=chat  key=6a00020102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d  flags=0  path=2 hops, 1-byte hash  route=aabb  last_advert=1767225600  lat=0.000000  lon=0.000000  lastmod=1767225601 | MyMesh.cpp:171 (writeContactRespFrame) | 2026-12-01-verify.log |
| END_OF_CONTACTS | radio→app | 04 01 b9 55 69 | end_of_contacts  lastmod=1767225601 | MyMesh.cpp:2404 | 2026-12-01-verify.log |
| SENT | radio→app | 06 01 78 56 34 12 e0 2e 00 00 | sent  route=flood  ack=0x12345678  timeout_ms=12000 | spec: MSG_SENT; MyMesh.cpp:1165 | — |
| CONTACT_MSG_RECV_V3 from Giulia | radio→app | 10 19 00 00 6a 00 02 01 02 03 ff 00 00 b9 55 69 61 72 65 20 79 6f 75 20 74 68 65 72 65 3f | contact_message_v3  from=6a0002010203  snr=6.25  path=direct  type=plain  timestamp=1767225600  "are you there?" | spec: CONTACT_MSG_RECV_V3; MyMesh.cpp:440 | — |
| CURR_TIME | radio→app | 09 00 b9 55 69 | curr_time  time=1767225600 | spec: PACKET_CURRENT_TIME; MyMesh.cpp:1283-1286 | — |
| NO_MORE_MESSAGES | radio→app | 0a | no_more_messages | spec: NO_MORE_MSGS; MyMesh.cpp:1421 | — |
| ADVERT push, known contact | radio→app | 80 5a 00 01 01 02 03 04 05 06 07 08 09 0a 0b 0c 0d 0e 0f 10 11 12 13 14 15 16 17 18 19 1a 1b 1c 1d | advert  key=5a00010102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d | MyMesh.cpp:363 | — |
| PATH_UPDATED push | radio→app | 81 6a 00 02 01 02 03 04 05 06 07 08 09 0a 0b 0c 0d 0e 0f 10 11 12 13 14 15 16 17 18 19 1a 1b 1c 1d | path_updated  key=6a00020102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d | MyMesh.cpp:409 | — |
| SEND_CONFIRMED push | radio→app | 82 78 56 34 12 29 09 00 00 | send_confirmed  ack=0x12345678  round_trip_ms=2345 | MyMesh.cpp:426 (spec page shows a 6-byte ack; firmware sends 4+4) | — |
| MSG_WAITING push | radio→app | 83 | message_waiting | spec: PACKET_MESSAGES_WAITING; MyMesh.cpp:471 | — |
| SENT, reply to a trace | radio→app | 06 00 78 56 34 12 88 13 00 00 | sent  route=direct  ack=0x12345678  timeout_ms=5000 | MyMesh.cpp:1829-1834 | — |
