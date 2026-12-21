# Bytes, files, and processes

Rasta's host layer provides built-in bytes, streams, Java NIO paths, process control,
script arguments, and JDK-backed hashing, compression, and ZIP helpers. The repository's
build, package, release, smoke, and benchmark scripts use these APIs directly. The full
member tables live in the
[host runtime reference](https://github.com/fralalonde/rasta/blob/main/doc/host.md).

## Bytes

Raw bytes use `b"..."` literals and a built-in `Bytes` type:

```rasta
fn main() {
    let magic = b"PK\x05\x06";
    print(magic.toHex());               // 504b0506
    print(magic.slice(0, 2).toText());  // PK
    print(magic.readU16Le(2));          // 1541 (0x0605)
}
```

Bytes are immutable, support structural equality, and provide slicing, concatenation,
searching, hexadecimal conversion, strict/lossy UTF-8 decoding, little-endian integer
reads, and `bytesBuilder()` for mutable construction. Text converts with `"text".bytes()`
or `bytes("text")`; `"text".byteLength` counts UTF-8 bytes.

## Streams

`Reader` and `Writer` compose bytes, files, builders, and process pipes:

```rasta
fn main() {
    let builder = bytesBuilder();
    let writer = builder.writer();
    writer.writeText("one\n");
    writer.writeText("love\n");
    writer.flush();

    let reader = builder.build().reader();
    print(reader.readLine()!);   // one
    print(reader.readLine()!);   // love
}
```

Readers support `read(count)`, `readAll()`, `readExact(count)`, `readLine()`,
`copyTo(writer)`, and `close()`. Writers support `write(bytes)`, `writeByte`,
`writeText`, `flush()`, and `close()`. I/O failures are `Err<IOException>` values.

`hashSha256Reader(reader)` hashes a stream as it is consumed, while
`hashSha256Bytes(bytes)` hashes an in-memory byte string. Both delegate to the JDK's
`MessageDigest`.

## Paths and files

The filesystem model is Java NIO `Path` plus `Files` operations, with Rust-like path
helpers:

```rasta
fn main() {
    let root = path("build/demo");
    root.createDirs()!;
    let file = root.join("data.bin");
    file.writeBytes(b"hello\x00world")!;
    print(file.name()!);        // data.bin
    print(file.extension()!);   // bin
    print(file.size()!);        // 11
    root.removeTree()!;
}
```

Paths resolve and normalize through NIO, expose `parent`, `name`, `stem`, `extension`,
`asPosix`, `relativeTo`, and carry filesystem methods for metadata, directory creation,
recursive copy/remove, moves, POSIX modes, binary/text IO, and buffered file streams.
`path.list()` and `path.walk()` return sorted `PathIter` values with `next() -> Path | ()`.
`cwdPath()`, `homePath()`, `tempDir(prefix)`, and `tempFile(prefix, suffix)` create the
common roots.

## Processes

`command(program)` builds a `Command`; `.status()` inherits stdio, `.output()` captures
stdout and stderr as bytes, and `.spawn()` exposes piped `Reader`/`Writer` handles:

```rasta
fn main() {
    let result = command("java").arg("-version").output()?;
    print(result.status);
    print(result.stderr.length > 0);
}
```

Commands accept `.arg`, `.cwd`, `.env`, `.envRemove`, `.clearEnv`, `.input(bytes)`, and
`.timeout(millis)`. A spawned `Process` has `.stdin`, `.stdout`, `.stderr`, `.wait()`,
`.waitTimeout(millis)`, `.exitCode()`, `.kill()`, and `.isAlive()`. `which(program)`
searches `PATH` and handles Windows executable suffixes.

## Script arguments and exit

Arguments after the script path go to the script unchanged, including `-` options:

```sh
rasta tool.rasta --output dist file.txt
```

```rasta
fn main() {
    print(scriptPath().name()!); // tool.rasta
    print(argCount());           // 3
    print(arg(0));               // --output
    exit(0);
}
```

`scriptPath()` returns the absolute script `Path`; `argCount()` and `arg(index)` expose
arguments; `exit(code)` stops with a process exit status. I/O errors use `Err<IOException>`.

## ZIP and compression

ZIP creation and reading are built on `java.util.zip` (`ZipFile`, `Deflater`, `Inflater`,
and `CRC32`) while exposing deterministic metadata and the stream/path APIs above:

```rasta
fn main() {
    let builder = bytesBuilder();
    let zip = zipWriter(builder.writer());
    zip.addText("hello.txt", "love", false)!;
    zip.finish()!;

    let reader = zipOpenBytes(builder.build())!;
    print(reader.read("hello.txt")!.toText()); // love
}
```

`zipWriter(writer)` supports `addBytes`, `addText`, `addFile`, and `addReader` with an
`executable` boolean; `finish()` writes the central directory. `zipOpen(path)` and
`zipOpenBytes(bytes)` return a `ZipReader` with `contains`, `read`, `namesReader`,
`extract`, `extractTo`, `extractPrefix`, and `close`. `deflateRaw`, `inflateRaw`, and `crc32`
expose raw compression and checksums over `Bytes`. See the
[host runtime reference](https://github.com/fralalonde/rasta/blob/main/doc/host.md) for the
full method table.
