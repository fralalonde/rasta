# Host runtime: bytes, files, streams, and processes

Rasta's bootstrap runtime exposes a native host layer for system scripts. Values are
implemented directly on Java NIO, Java streams, and `ProcessBuilder`, so they work in the
Truffle runtime and in GraalVM Native Image builds. The repository's build, package,
release, smoke, and benchmark scripts are written directly against this runtime
(`scripts/*.rasta`, `scripts/lib/*.rasta`, and `bench/run_bench.rasta`).

I/O failures are returned as `Err<IOException>`. Use `try`, `!`, `?`, or `match` to handle
them. Integer filesystem metadata and process exit codes are ordinary `Int` values.

## Bytes

Raw bytes are a built-in value type, `Bytes`. Byte strings use `b"..."` literals with the
escapes `\n`, `\t`, `\r`, `\0`, `\"`, `\\`, and `\xNN`:

```rasta
let magic = b"PK\x05\x06";
print(magic.toHex());           // 504b0506
print(magic.length);            // 4
print(magic.get(0));            // 80
print(magic.slice(0, 2).toText()); // PK
```

`Bytes` is immutable and compares structurally with `==` / `!=`.

| Member | Meaning |
|---|---|
| `bytes.length` | Byte count; `len(bytes)` and `.len()` also work |
| `bytes.isEmpty()` | True for zero bytes |
| `bytes.get(index)` | Unsigned byte `0..255`; out of bounds panics |
| `bytes.slice(start, end)` | Half-open copy; out of bounds panics |
| `bytes.concat(other)` / `bytes + other` | Concatenation |
| `bytes.startsWith(prefix)`, `endsWith(suffix)`, `contains(part)` | Byte search |
| `bytes.indexOf(part)`, `lastIndexOf(part)` | Byte offset or `-1` |
| `bytes.readU16Le(offset)`, `readU32Le(offset)`, `readU64Le(offset)` | Little-endian unsigned reads |
| `bytes.toHex()` | Lowercase hexadecimal text |
| `bytes.toText()` | Strict UTF-8 `Text | Err<Text>` |
| `bytes.toTextLossy()` | UTF-8 decode with replacement characters |
| `bytes.reader()` | Reader over these bytes |
| `bytes.writeTo(writer)` | Write all bytes to a Writer |

Constructors and helpers:

- `bytes(text)` — UTF-8 bytes of `Text`; `text.bytes()` is the native method form.
- `bytesFromHex(text)` — parse hexadecimal text, returning `Bytes | Err<Text>`.
- `text.byteLength` — UTF-8 byte count without allocating bytes.
- `bytesBuilder()` — mutable `BytesBuilder` with `push(byte)`, `extend(bytes)`,
  `write(bytes)`, `writeText(text)`, `writeU16Le`, `writeU32Le`, `writeU64Le`, `build()`,
  `clear()`, `length`, and `writer()`.

## Streams

`Reader` and `Writer` are byte streams composable with files, in-memory bytes, process
pipes, hashing, and archive formats.

| Reader | Meaning |
|---|---|
| `reader.read(count)` | Read up to `count` bytes (`Bytes`), empty at EOF |
| `reader.readAll()` | Read to EOF as `Bytes` |
| `reader.readExact(count)` | Read exactly `count` bytes or return `Err<IOException>` |
| `reader.readLine()` | One text line without line ending, `()` at EOF |
| `reader.copyTo(writer)` | Copy to EOF, returning byte count |
| `reader.close()` | Close the stream |

| Writer | Meaning |
|---|---|
| `writer.write(bytes)` / `writer.writeByte(byte)` / `writer.writeText(text)` | Write bytes |
| `writer.flush()` / `writer.close()` | Flush or close |

Sources and sinks are created by existing values:

```rasta
let text = "one\nlove";
let reader = text.bytes().reader();
print(reader.readLine());      // one

let builder = bytesBuilder();
builder.writer().writeText("hello");
print(builder.build().toText()); // hello

let out = path("notes.txt");
out.writeBytes(b"hello")!;
let copy = bytesBuilder();
out.reader()!.copyTo(copy.writer())!;
print(copy.build().toText());  // hello
```

`hashSha256Bytes(bytes) -> Text` and `hashSha256Reader(reader) -> Text | Err<IOException>`
compute lowercase SHA-256 over bytes or a consumed stream.

## Paths and files

Paths are the Java NIO `Path` model: `path(text)`, `cwdPath()`, `homePath()`, plus
`tempDir(prefix) -> Path | Err<IOException>` and `tempFile(prefix, suffix) -> Path | Err<IOException>`.

`Path` operations use NIO resolution and active-platform separators. Methods accepting a
path argument also accept `Text`.

| Path member | Meaning |
|---|---|
| `path.text()` / `path.toString()` | Native path string |
| `path.name()`, `path.parent()`, `path.stem()`, `path.extension()` | Path components (`Text | ()` / `Path | ()`) |
| `path.isAbsolute()`, `path.normalize()`, `path.absolute()`, `path.real()` | Path resolution (`real` returns `Path | Err<IOException>`) |
| `path.join(other)` / `path.resolve(other)`, `path.relativeTo(base)` | Join and relativize |
| `path.startsWith(other)`, `path.endsWith(other)`, `path.asPosix()` | Prefix/suffix tests and `/` rendering |
| `path.exists()`, `path.isFile()`, `path.isDirectory()`, `path.size()`, `path.lastModified()` | Metadata |
| `path.createDir()`, `path.createDirs()`, `path.remove()`, `path.removeTree()` | Directory and cleanup operations |
| `path.copyTo(dest)`, `path.copyTree(dest)`, `path.moveTo(dest)`, `path.chmod(mode)` | Copy, move, and POSIX mode changes |
| `path.readBytes()`, `path.writeBytes(bytes)`, `path.appendBytes(bytes)` | Binary file I/O |
| `path.readText()`, `path.writeText(text)`, `path.appendText(text)` | UTF-8 text file I/O |
| `path.reader()`, `path.writer()`, `path.appendWriter()` | Buffered file streams |
| `path.list()`, `path.walk()` | Sorted direct children or all descendants as `PathIter` |
| `path.tempDir(prefix)`, `path.tempFile(prefix, suffix)` | Create temporary entries inside this directory |

`PathIter` has `next() -> Path | ()` and `length` (remaining count). `walk()` excludes the
root path and follows no symlinks.

```rasta
let root = path("build/out");
root.createDirs()!;
root.join("data.bin").writeBytes(b"\x00\x01")!;
let iter = root.walk()!;
match iter.next() {
    () => print("empty"),
    entry => print(entry.name()!),
}
root.removeTree()!;
```

The existing `std.fs` text helpers remain available for simple Text paths.

## Processes

`command(program)` creates a `Command` builder backed by Java `ProcessBuilder`. The child
inherits the current environment by default.

```rasta
let java = which("java");
match java {
    () => print("java missing"),
    exe => {
        let result = command(exe.toString())
            .arg("-version")
            .output()!;
        print(result.status);          // 0
        print(result.stderr.length);   // bytes captured from stderr
    },
}
```

| Command member | Meaning |
|---|---|
| `.arg(text)` | Append one argument; chainable |
| `.cwd(path)`, `.env(key, value)`, `.envRemove(key)`, `.clearEnv()` | Working directory and environment |
| `.input(bytes)`, `.timeout(millis)` | Output() stdin bytes and timeout |
| `.status() -> Int | Err<IOException>` | Run with inherited stdin/stdout/stderr |
| `.output() -> ProcessOutput | Err<IOException>` | Capture stdout/stderr; returns `.status`, `.stdout: Bytes`, `.stderr: Bytes` |
| `.spawn() -> Process | Err<IOException>` | Start with piped stdin/stdout/stderr |

A spawned `Process` exposes:

- `.stdin` (`Writer`), `.stdout` (`Reader`), `.stderr` (`Reader`)
- `.wait() -> Int | Err<IOException>`
- `.waitTimeout(millis) -> Bool | Err<IOException>`
- `.exitCode() -> Int | ()`
- `.kill()`, `.isAlive()`

`which(program) -> Path | ()` searches `PATH` (and `PATHEXT` on Windows). Windows `.cmd`
and `.bat` programs are launched through `cmd /c` automatically. Process streams are
available to the same `Reader`/`Writer` abstraction used by files and hashing.

## Script arguments and exit

A script receives arguments after its path. Options beginning with `-` are passed to the
script unchanged:

```sh
rasta scripts/tool.rasta --output dist input.txt
```

```rasta
fn main() {
    print(scriptPath().name()!); // tool.rasta
    print(argCount());           // 3
    print(arg(0));               // --output
    print(arg(1));               // dist
    print(arg(2));               // input.txt
    exit(0);
}
```

- `scriptPath() -> Path` — absolute normalized path of the running script.
- `argCount() -> Int` — number of script arguments.
- `arg(index) -> Text` — argument by zero-based index; out of bounds panics.
- `exit(code: Int) -> Never` — stop execution with process exit status `code`.

## ZIP, compression, and hashing

The archive and hash APIs use the JDK's implementations (`java.util.zip`, `MessageDigest`,
`CRC32`, `Deflater`, and `Inflater`); Rasta only supplies the typed value and stream layer.

```rasta
let builder = bytesBuilder();
let zip = zipWriter(builder.writer());
zip.addText("dir/hello.txt", "hello", false)!;
zip.addBytes("bin/run", b"#!/bin/sh\n", true)!;
zip.finish()!;

let reader = zipOpenBytes(builder.build())!;
print(reader.contains("dir/hello.txt"));   // true
print(reader.read("dir/hello.txt")!.toText()); // hello
```

- `zipWriter(writer: Writer) -> ZipWriter`: writes deterministic ZIPs (fixed 1980-01-01
  timestamps, UTF-8 names, deflate/store, POSIX file modes from the executable flag).
  `addBytes(name, bytes, executable)`, `addText(name, text, executable)`,
  `addFile(name, path, executable)`, `addReader(name, reader, executable)` add entries;
  `finish()` writes the central directory and flushes the writer.
- `zipOpen(path: Path | Text) -> ZipReader | Err<IOException>` reads a local archive with
  `ZipFile`; `zipOpenBytes(bytes) -> ZipReader | Err<IOException>` reads an in-memory
  archive. `ZipReader` has `namesReader()` (newline-separated names as a `Reader`),
  `contains(name)`, `read(name)`, `extract(name, destDirectory)`,
  `extractTo(destDirectory)`, `extractPrefix(prefix, destDirectory)`, and `close()`.
  Extraction rejects absolute and `..` paths.
- `deflateRaw(bytes) -> Bytes`, `inflateRaw(bytes) -> Bytes | Err<Text>`, and
  `crc32(bytes) -> Int` expose raw DEFLATE and CRC-32 over `Bytes`.
- `hashSha256Bytes(bytes) -> Text` and `hashSha256Reader(reader) -> Text | Err<IOException>`
  use `MessageDigest.getInstance("SHA-256")` and return lowercase hex.
