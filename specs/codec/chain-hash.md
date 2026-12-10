# Codec table: game chain hash

The running hash of a game (`docs/protocol.md` §3.4) and the 2-digit checksum `CC` that every message after the
invite carries. Each row is a test case: the runner computes the hash from the row's input and compares it with
`hash` (all 32 bytes, hex) and `CC`.

- `c0` = SHA-256 of the ASCII text `MCC1` + game ID + inviter's colour (`w` or `b`).
- `cN` = SHA-256 of the previous hash's 32 bytes + the move's 3 ASCII characters as sent on air (from, to,
  promotion or `-`). `c0 + Mc-` means: the bytes of c0, then the text `Mc-`.
- `cF` = SHA-256 of the ASCII text `MCCF` + game ID + ply (2 digits) + the 46 board digits, after a full-board
  reset (§3.5). The game continues from it as from any other hash.
- `CC` = the first 12 bits of the hash, as 2 digits.

Rows use the fictional game `Kq`, a short legal game in which the inviter plays White: 1. e4 Nf6 2. e5 d5 3. exd6
e.p. g6 4. Nf3 Bg7 5. Be2 O-O 6. dxc7 Nc6 7. cxd8=Q Rxd8 8. O-O. It covers both castlings, en passant and a
promotion that captures. The rows were computed by a script written separately from the client's code, with
Python's own SHA-256.

| step | position | input | hash | CC |
|---|---|---|---|---|
| c0 | start, inviter plays White | `MCC1Kqw` | 51c09414ac33b9748dbe2a2f7384b948f81da6bb94b156d1eef0cc61b06a16ac | Uc |
| c0 | start, inviter plays Black | `MCC1Kqb` | 55a4bf1bc07bc73ee101a9b17927ed6a2a9a505b8314c40e40db6ae638d9fbe4 | Va |
| c1 | after 1. e4 (e2-e4) | `c0 + Mc-` | 64df001ec51c78b064134701eb7417b4c9880836c61980cbe28d3e1bea4e2d66 | ZN |
| c2 | after 1... Nf6 (g8-f6) | `c1 + -t-` | edf84bc3a216fd2cd373abe4c833a16f7963237a69d2eb199ec1cbe572c2a41f | 7f |
| c3 | after 2. e5 (e4-e5) | `c2 + ck-` | 02d05514fc835924767a60875082445f64228ea6d113da56a57830fc1df25f96 | At |
| c4 | after 2... d5 (d7-d5) | `c3 + zj-` | 6677ec96059a19b2826c3f09af76c57927d9fb76ad767135a5846c7dfa21dfb6 | Zn |
| c5 | after 3. exd6 e.p. (e5-d6) | `c4 + kr-` | a6d7259c3f4735409fbd7ba0cb87f731fd2563f3e99d93276690c4cc8edc3b7c | pt |
| c6 | after 3... g6 (g7-g6) | `c5 + 2u-` | f2073e67998d8e075c7e3ec1454d126706dbf0dfc911ea66e9f0b8ccaf37611d | 8g |
| c7 | after 4. Nf3 (g1-f3) | `c6 + GV-` | 340c9419f46dd597b2ef8d3f3eb959eec825499e1ffc999a20c47735b2fa9cfe | NA |
| c8 | after 4... Bg7 (f8-g7) | `c7 + 92-` | d347c00d9f5db53da4ba7d1c4c33e65c3a85213cfdae14abce740fe58ebcd683 | 00 |
| c9 | after 5. Be2 (f1-e2) | `c8 + FM-` | ee9a37cb4ad6b1941c62889b44b1fccc439c44fea3a4ba48e01da5b37d3721b2 | 7p |
| c10 | after 5... O-O (e8-g8) | `c9 + 8--` | 03dc8991df93e9b224ab6e68101ecc39e1832056dfbd8f1257e304a0d9f3b95c | A9 |
| c11 | after 6. dxc7 (d6-c7) | `c10 + ry-` | 2af6aa4404671d2920a91df26a96adfb263f4a08cad4f49a20a4bd62be973c78 | Kv |
| c12 | after 6... Nc6 (b8-c6) | `c11 + 5q-` | 211f9c3a483b242c3e8d835d92e80df0d240f899aff2fe4f79273fc3f46e52de | IR |
| c13 | after 7. cxd8=Q (c7-d8=q) | `c12 + y7q` | 218a5d789d258d749641c9cab531841b64ded4062df95f3caf1c540a54f09785 | IY |
| c14 | after 7... Rxd8 (f8-d8) | `c13 + 97-` | a27882719b3a505f74e8fb161b1148a9e9d5765228612e8b2e9f95e66eb1f5a4 | on |
| c15 | after 8. O-O (e1-g1) | `c14 + EG-` | 26894e44b0a9c09fa6beefcd6ddeaccf3888369114d4d7019fe21953643d1c49 | Jo |
| cF ply 0 | full board reset: start position (`rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0`) | `MCCFKqAAQjVjJBEREREAAAAAAAAAAAAAAAAAAAAAmZmZmcq966x4AA` | 41f29bcc51c42ecee1ed5b74fd13b93bae7d2f33a8ebc74487c041071273ecbd | Qf |
| cF ply 5 | full board reset: position after 3. exd6 e.p. (`rnbqkb1r/ppp1pppp/5n2/3P4/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0`) | `MCCFKqAFQjVjJBERAREAAAAAAAAAAAABAAAAAAoAmZCZmcq96wz4AA` | 74b4eae3f2b95c654192e1c4690001537883ea5a21629110f06fad8fd5e1b1e2 | dL |
| cF+1 | after the reset at ply 5, then 3... g6 (g7-g6) | `cF ply 5 + 2u-` | bba3ca0b3ce8e087a8826fa762b02c3f777ed83242cd7595add722b897aa0454 | u6 |
