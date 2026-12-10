# Table: packet sizes on air

How many bytes a packet takes on air, as the firmware builds it (MeshCore commit 0ec90837). The simulated mesh
uses these sizes in its air log; the protocol relies on them (`docs/protocol.md` §4).

Layout of a packet (`Packet::writeTo`, `src/Packet.cpp:52-63`): header 1, transport codes 4 (only on a
region-scoped flood), path_len 1, path, payload.

- `dm` = direct message (`Mesh::createDatagram`, `src/Mesh.cpp:488-510`): dest hash 1 + src hash 1 + MAC 2 +
  encrypted, where encrypted = 16 × ceil((5 + text + extra) / 16), extra = 2 when attempt > 3
  (`BaseChatMesh::composeMsgPacket`, `src/helpers/BaseChatMesh.cpp:463-483`; `Utils::encrypt`, `src/Utils.cpp:85-125`).
- `ack` = 6-byte ACK (`Mesh::createAck`, `src/Mesh.cpp:560-572`; 6 bytes from `BaseChatMesh.cpp:254-258`).
- `multi-ack` = 1 + 6 bytes (`Mesh::createMultiAck`, `src/Mesh.cpp:574-587`).
- `path-return` = ACK carried in a returned path (`Mesh::createPathReturn`, `src/Mesh.cpp:448-486`): dest 1 + src 1
  + MAC 2 + encrypted(path_len 1 + inner path + extra type 1 + ACK 6).

`path` = bytes of the packet's own path field; `inner` = path bytes carried inside a path return. `-` = not used.

| case | packet | text | attempt | path | scoped | inner | bytes |
|---|---|---|---|---|---|---|---|
| a move to a neighbour | dm | 11 | 0 | 0 | no | - | 22 |
| an invite to a neighbour | dm | 6 | 0 | 0 | no | - | 22 |
| a move over 3 hops, 1-byte IDs | dm | 11 | 0 | 3 | no | - | 25 |
| a move over 2 hops, 3-byte IDs | dm | 11 | 0 | 6 | no | - | 28 |
| a move flooded in a region | dm | 11 | 0 | 0 | yes | - | 26 |
| 12 bytes of text need a second block | dm | 12 | 0 | 0 | no | - | 38 |
| a move sent with attempt 4 needs a second block | dm | 11 | 4 | 0 | no | - | 38 |
| 9 bytes of text with attempt 4 still fit one block | dm | 9 | 4 | 0 | no | - | 22 |
| the full board | dm | 54 | 0 | 0 | no | - | 70 |
| the longest text | dm | 160 | 0 | 0 | no | - | 182 |
| an ACK to a neighbour | ack | - | - | 0 | no | - | 8 |
| an ACK over 2 hops | ack | - | - | 2 | no | - | 10 |
| an ACK flooded in a region | ack | - | - | 0 | yes | - | 12 |
| the extra ACK (multi_acks on) | multi-ack | - | - | 0 | no | - | 9 |
| ACK in a path return, neighbour | path-return | - | - | 0 | no | 0 | 22 |
| ACK in a path return over 8 hops, flooded in a region | path-return | - | - | 0 | yes | 8 | 26 |
| ACK in a path return over 9 hops needs a second block | path-return | - | - | 0 | no | 9 | 38 |
