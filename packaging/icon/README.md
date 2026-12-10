# App icon

`icon-1024.png` is the source. The other files are made from it on macOS:

- `src/main/resources/meshcorechess/icon/icon-{16,32,64,128,256,512}.png` (window, Dock, taskbar): `sips -z N N`.
- `MeshCoreChess.icns` (macOS installer): an iconset of 16 to 512 px, each also at @2x, then `iconutil -c icns`.
- `MeshCoreChess.ico` (Windows installer): PNG images of 16, 24, 32, 48, 64 and 256 px in one ICO file.
- `MeshCoreChess.png` (Linux installer): the 512 px image.
