---
sidebar_label: 'WASI Preview 1'
sidebar_position: 3
toc_max_heading_level: 4
---

# WASI Preview 1

[WASI Preview 1] lets a WebAssembly program (the guest) use services provided by
your application (the host). WEH provides these services on the JVM, Android
and Kotlin/Native. They include file access, standard input and output, clocks
and random bytes.

To compile a C or C++ program that uses WASI, see
[Emscripten Standalone Mode](Emscripten.md#emscripten-standalone-mode).

## File system access

Your application's Kotlin target selects one of four
[file system implementations](#implementation-specifics). You configure
which directories the guest can access in the same way on all four.

### Choosing which directories the guest can access

By default, the guest can access files only in directories you share with it.
WASI calls these *preopened directories*. You choose the name the guest sees
for each directory. At startup, the guest receives an open descriptor for
each one.

This example makes an existing directory called `work` available to the guest
as `/data`. Here, `runGuest` is your application's function for running the program.

```kotlin
EmbedderHost {
    fileSystem {
        addPreopenedDirectory("work", "/data")
    }
}.use { host -> runGuest(host) }
```

When the guest opens `report.txt` relative to the directory descriptor for
`/data`, it opens `work/report.txt` on the host. WEH rejects paths such as
`../private.txt` that lead outside the shared directory. The same rule
applies when following symbolic links.

On [Java NIO](#nio-shared-directories), the host must also prevent other
programs from changing the shared directory or the path to it while the
guest runs.

For a trusted [Emscripten](Emscripten.md) program that needs access beyond these
directories, you can set `unrestricted = true` inside `fileSystem { ... }`.
This allows the guest to access other paths available to the host process.
The setting applies to every guest that shares that file system.

### File names and paths

WASI and Emscripten guests pass paths as UTF-8. Malformed UTF-8 results in
`INVAL`. Directory listings skip names that cannot be decoded as valid Unicode.
A literal `�` (U+FFFD) is valid and remains visible.

WEH preserves case and Unicode normalization. It passes `Café` and `café` to
the host as distinct names. The same applies to `é` written as a single character
(NFC) or as `e` followed by a combining accent (NFD). The host file system decides
whether the names refer to the same file and which spelling appears in a listing.

## Known limitations {#current-known-limitations-of-the-wasi-preview-1-implementation}

WEH is tested against the [WASI Testsuite] with some platform-specific exceptions.

* **File system support.** The host file system determines which characters
  and name lengths it accepts, how it compares names and whether it supports
  hard links and symbolic links. For example, Windows restricts `?` and `:`
  in file names. Some Android storage providers limit a name to 255 UTF-8 bytes.
  The host also determines directory listing order. Sort entries in the guest
  if their order matters.
* **Path isolation.** How WEH enforces [WASI path sandboxing] depends on the
  target. [Linux Native](#linux-shared-directories) uses kernel checks during
  path resolution. On platforms where WEH resolves symbolic links in several
  steps, use a private working directory if you need to prevent interference
  from other processes.
* **Host fingerprinting.** A guest can often identify the host operating system
  and file system from their behavior, even with access to a single directory.
  Clues include which characters file names can contain, length limits, case
  and Unicode handling, directory order, timestamp precision, error codes
  and how symbolic links and hard links behave.
* **Host inode numbers.** File metadata and directory listings can expose
  the host's actual inode numbers to the guest.
* **Network sockets.** WASI Preview 1 provides no function for creating
  sockets. WEH returns `NOTSUP` for `sock_accept`, `sock_recv` and `sock_send`.
  `sock_shutdown` returns `BADF` for an invalid descriptor, `NOTSOCK` for a
  descriptor that is not a socket and `NOTSUP` for a socket.
* **Clocks.** The `process_cputime_id` and `thread_cputime_id` clocks are
  unavailable on some targets, including the JVM. Precision varies on targets
  that support them.
* **Atomicity.** A single WASI call can require several steps on the host.
  For example, [concurrent appends on NIO](#nio-shared-directories) can
  overwrite each other's data.
* **Directory pagination.** The guest can miss entries or see them twice
  if a directory changes while it is [reading the listing](#reading-a-directory)
  in several calls.
* **Polling regular files.** A [read event](#polling-regular-files) from
  `poll_oneoff` reports `nbytes = 0` even when unread data remains.
* **Descriptor rights.** WEH does not support the Preview 1 descriptor rights
  model. Use host permissions and share only the directories the guest needs.
* **Symbolic links on Windows.** Windows distinguishes file links from
  directory links at creation time. If the target is missing or inaccessible,
  `path_symlink` can create a file link. Create the target directory first
  so the guest can traverse the link.

## File system implementations {#implementation-specifics}

WASI gives the guest a common set of file operations. WEH implements them
with Java NIO on the JVM and Android. Kotlin/Native applications can use
the operating system's own APIs for opening files and resolving paths.
These APIs differ across Linux, Apple platforms and Windows, so WEH has
a separate native implementation for each.

For example, on the same Linux computer, a JVM application uses Java NIO
and a `linuxX64` application uses the native Linux implementation.

* [**Java NIO**](#java-nio) runs on the JVM and Android.
* [**Linux Native**](#linux-native) supports `linuxX64` and `linuxArm64` on Linux 5.8 or later.
* **Apple Native** supports `macosArm64`, `macosX64`, `iosArm64`, `iosX64` and `iosSimulatorArm64`.
* [**Windows Native**](#windows-native) supports `mingwX64`.

On all targets, the default `EmbedderHost` runs most operations on a given
file system one at a time. Directory iteration can overlap other calls.
Separate hosts have no shared lock, even if they use the same directory.

### WEH's NIO implementation {#java-nio}

On the JVM and Android, WEH gives the guest direct access to files in the
directories you share. Your application can prepare inputs and read results
using the standard Java file APIs. Changes the guest makes persist after it
exits. Where the file system supports symbolic links, the guest can follow
relative links within a shared directory.

#### Multiple threads in one runtime {#nio-threads}

**Run file operations one at a time.** WEH's NIO implementation does not
support concurrent file operations from multiple threads. If your runtime
uses several threads, coordinate access across the entire operation,
including any directory reads. Keep descriptors open until all calls
using them finish.

#### Shared directories and external changes {#nio-shared-directories}

**Give each guest a private working directory.** The host must prevent
other runtimes, application threads and processes from modifying the
guest's files or directories. For example, two runtimes appending to the
same file can both find the same end position before either writes.
One write can overwrite the other even if both report success.

Keep the path to the working directory stable too. WEH checks each path
component and follows relative symbolic links before passing the resulting
absolute path to NIO. If another process replaces a directory between these
steps, the same path can lead to a different file, possibly outside the
shared directory. An external rename can also make an open directory
inaccessible to the guest.

For a batch job, copy inputs into the working directory before starting
the guest and collect outputs after closing the host.

<details>
<summary>Would Java's SecureDirectoryStream allow external changes?</summary>

[`SecureDirectoryStream`] can keep an open directory usable after a rename.
Only some Java file systems support it. Even there, it cannot create directories
or links or read a symbolic link's target relative to the open directory.
WEH would still need a stable path for these operations.

</details>

#### Renaming and deleting open files

A successful `path_rename` moves the file atomically. On file systems that
support replacement, you can write a temporary file in the same directory,
close it and rename it over the output. Readers opening the output see
either the old file or the new one.

WEH requests [`ATOMIC_MOVE`]. If the file system cannot move the file
atomically, for example across volumes, WEH returns `NOTSUP`. It never
retries by copying and deleting the source.

Whether the guest can replace an open file depends on the NIO provider.
On Linux and macOS, the default provider normally lets the guest replace
the output file while readers still have it open. On Windows, the same
`path_rename` call can fail with `ACCES` or `IO`. If the guest must also run
on Windows, close all descriptors for the output file before replacing it.

The default Windows provider also cannot atomically replace an existing
empty directory. In that case, `path_rename` returns `NOTSUP`.

**Finish metadata operations before deleting or replacing an open file.**
If `path_unlink_file` deletes a file or `path_rename` replaces it, the guest
can still read and write through descriptors it opened under the removed
name. Those descriptors still refer to the original file. However, WEH's
NIO implementation returns `NOENT` for `fd_filestat_get` and
`fd_filestat_set_times` on those descriptors, even if another hard link to
the file exists.

On Windows, deleting an open file can fail. Even if deletion succeeds,
the name may remain unavailable for reuse until all open descriptors
for the file are closed.

#### Other NIO limitations

* **File identity.** If the NIO provider does not expose Unix inode numbers,
  WEH generates them. Different files can then share an inode number. If
  the provider also lacks a stable file key, renaming a file can change its
  inode number, and hard links to the same file can report different numbers.
* **Timestamp precision.** Precision varies by operating system and file
  system, even on the same JDK. If you support JDKs earlier than 26, test
  timestamp updates on symbolic links. Some older Unix JDKs truncated
  timestamps to microseconds when updating the link itself (JDK-8343417,
  fixed in JDK 24).
* **Hard links to symbolic links on macOS.** Without `SYMLINK_FOLLOW`,
  `path_link` creates a separate symbolic link with the same target path
  (JDK-8344633). The new link has its own inode, and the original's link
  count stays unchanged. Updating the timestamps of one symbolic link
  leaves the other link's timestamps unchanged.
* **File allocation and resizing.** Extending a file can be slow because NIO
  writes zeros. Use `maxZeroFillBytesPerOperation` to limit this work per call.
  `fd_allocate` does not guarantee physical space for an existing sparse range.
* **File flags.** On regular files, `fd_fdstat_set_flags` changes only `APPEND`.
  A request to change other flags can succeed without changing them.

#### Android storage and app permissions

For writable files, give the guest a subdirectory of [`Context.filesDir`].
If the user selects a document through the [Storage Access Framework], the
app receives a URI. WEH needs a file system path, so copy the document into
the guest directory and export the result through the document provider.

* **Hard links.** Android's [app sandbox policy] prevents ordinary apps from
  creating hard links to regular files, even in their own data directories.
* **Timestamps.** Android NIO can round access and modification times to
  microseconds. Updating one can also reduce the precision of the other.
  Setting a symbolic link's own timestamps can return `NOTSUP`.
* **Shared and external storage.** File visibility, name limits and link
  support depend on the volume and the app's permissions. An overly long
  name can produce `IO` instead of `NAMETOOLONG`.

### WEH's Linux Native implementation {#linux-native}

On Linux Native, guests can work with files that other applications also use.
Open descriptors keep referring to the original files after a rename or unlink.

#### Multiple threads in one runtime {#linux-threads}

Multiple threads can issue file operations. Keep descriptors open and avoid
renumbering them while they are in use. Read from a given directory descriptor
on one thread at a time. If threads share a file position, coordinate calls
that depend on that position, such as a seek followed by a read.

#### Shared directories and external changes {#linux-shared-directories}

Other runtimes and processes can modify the same directory. By default,
WEH uses the kernel's [`RESOLVE_BENEATH`] check to keep path resolution
within the starting directory. A lookup can still fail if another process
moves or removes the entry. If an update depends on a file's current
contents, coordinate the entire read-modify-write sequence with other writers.

### WEH's Windows Native implementation {#windows-native}

Hard links to the same file share an inode number. On file systems with
128-bit file IDs, such as ReFS, different files can also share a 64-bit
WASI inode number.

## Reading a directory

A guest calls `fd_readdir` with a buffer for directory entries. If the listing
does not fit, the guest can read it in several calls. A *cookie* tells WEH
where to resume.

Start with cookie `0`. Each entry's `d_next` field holds the cookie for the
following entry. To continue, pass the `d_next` value from the last **complete**
entry. If the buffer contains no complete entry, retry with the same cookie
and a larger buffer. A call that fills less than the available space marks
the end of the listing.

On Java NIO, Apple Native and Windows Native, each `FileSystem` keeps track
of the current position in up to 16 directory listings at a time.
The guest can keep more directories open and use cookies to resume any
of them.

If the guest alternates between more than 16 listings, WEH may need to
scan a directory from the beginning to find the requested position.
This can be slow for large directories. Linux Native uses positions
supplied by the operating system, so the 16-listing limit does not apply.

If the directory changes between calls, the guest can miss entries or
see them twice.

[WASI Preview 2] uses a stream of directory entries instead.

## Polling regular files

When the guest polls a regular file for reading, `poll_oneoff` returns an
`FD_READ` event immediately, even at the end of the file. To detect the end
of the file, call `fd_read` with a nonempty buffer and check whether it
succeeds with zero bytes read.

WASI Preview 1 defines [`nbytes`] as the number of bytes available to read
or write. WEH departs from this requirement by always reporting zero for
regular files. This avoids extra system calls to query the file size and
current position each time the guest polls for reading.

In practice, runtimes differ in what they report for regular file reads.
Like WEH, Endive, wazero and Node.js (uvwasi) report `0` when they return
an `FD_READ` event. Wasmtime reports `1` even at the end of the file.
KWasm and WAMR's native POSIX backend try to report the number of bytes
remaining. On Linux, a single regular file subscription can also cause
Node.js to fail the entire `poll_oneoff` call with `PERM`.

For portable code, choose a read buffer size independently of `nbytes`.

## Error codes across implementations

Java can report several file system errors as a generic I/O exception.
The guest can then receive `IO` where a native implementation would return
a more specific error. Even specific codes can differ between targets.

* **Seeking past the largest signed 64-bit offset.** A relative `fd_seek`
  returns `OVERFLOW` on NIO and `INVAL` on Windows Native.
* **Writing to a read-only descriptor.** `fd_write` returns `BADF` on NIO.
  Windows Native can return `NOTCAPABLE`.

### Migrating from Node.js

These differences apply to all four WEH implementations. The comparison
uses [`node:wasi`] in Node.js 26.5.0 with uvwasi 0.0.23 on Linux.

* **Reading a symbolic link.** For a four-byte target, `path_readlink`
  succeeds with a four-byte buffer in WEH. Node.js needs an extra byte
  for a terminator and returns `NOBUFS` without it.
* **Renumbering a descriptor.** For an unused descriptor number,
  `fd_renumber(fd, fd)` returns `BADF` in WEH and succeeds in Node.js.

## Guest memory

WASI functions exchange data with the guest through its linear memory. For example,
`fd_write` reads data from guest memory, writes it to a file descriptor and
stores the byte count back in guest memory. The guest can define its own
memory or import one.

See [WebAssembly memory](Memory.md#how-wasi-preview-1-accesses-memory) for a complete
`fd_write` example and [the defaults for each binding](Memory.md#wasi-binding-setup).

## Random bytes

The default JVM host uses `java.security.SecureRandom` for `random_get`.
You can supply your own entropy source.

[WASI Preview 1]: https://wasi.dev/
[WASI Testsuite]: https://github.com/WebAssembly/wasi-testsuite
[WASI Preview 2]: https://github.com/WebAssembly/wasi-filesystem/blob/main/wit/types.wit
[`RESOLVE_BENEATH`]: https://man7.org/linux/man-pages/man2/openat2.2.html
[WASI path sandboxing]: https://github.com/WebAssembly/wasi-filesystem/blob/main/path-resolution.md
[`SecureDirectoryStream`]: https://docs.oracle.com/en/java/javase/24/docs/api/java.base/java/nio/file/SecureDirectoryStream.html
[`ATOMIC_MOVE`]: https://docs.oracle.com/en/java/javase/24/docs/api/java.base/java/nio/file/Files.html#move(java.nio.file.Path,java.nio.file.Path,java.nio.file.CopyOption...)
[`Context.filesDir`]: https://developer.android.com/training/data-storage/app-specific
[Storage Access Framework]: https://developer.android.com/training/data-storage/shared/documents
[app sandbox policy]: https://android.googlesource.com/platform/system/sepolicy/+/804d99ac76541521336b9dff38514f3e887ea963/private/app_neverallows.te
[`nbytes`]: https://github.com/WebAssembly/WASI/blob/snapshot-01/phases/snapshot/docs.md#event_fd_readwrite.nbytes
[`node:wasi`]: https://nodejs.org/docs/latest-v26.x/api/wasi.html
