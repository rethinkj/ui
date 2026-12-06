package com.rethinkj.ui.natives;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_CHAR;
import static java.lang.foreign.ValueLayout.JAVA_INT;

import com.rethinkj.ui.natives.Manifest.Library;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Finds and loads the native libraries that core calls through the Foreign Function and Memory
 * API, by their logical names such as {@code sdl3} and {@code wgpu_native}.
 *
 * <p>The libraries of a platform such as {@code windows-x64} come in the JAR {@code
 * rethinkj-ui-natives-<platform>}, under {@code META-INF/rethinkj-ui/natives/<platform>/}, with a
 * {@code manifest.txt} that lists them in load order with their versions and SHA-256 hashes (see
 * {@link Manifest}). On first use they are unpacked into a cache folder per user, in a subfolder
 * named after their hashes, and loaded from there by absolute path. Each file is written to a
 * temporary file, checked against its hash and moved into place in one step, so processes that
 * start at the same time do not disturb each other, and a file in place is one that was checked. A
 * cached file of the size its library has in the JAR is therefore used as it is, without reading
 * it; one of another size is replaced.
 *
 * <p>Two system properties change this:
 *
 * <ul>
 *   <li>{@value #DIR_PROPERTY} names a folder that holds the libraries and their {@code
 *       manifest.txt}, as the natives JAR has them. They are loaded from there, without checking
 *       their hashes; nothing is unpacked and nothing is read from the class path. This is for
 *       packaged apps and GraalVM native image.
 *   <li>{@value #CACHE_PROPERTY} names the cache folder, instead of {@code
 *       %LOCALAPPDATA%\rethinkj-ui\natives} on Windows and {@code
 *       $XDG_CACHE_HOME/rethinkj-ui/natives} (by default {@code ~/.cache/rethinkj-ui/natives}) on
 *       Linux.
 * </ul>
 *
 * <p>On Linux, before unpacking into the cache or loading from a packaged app's {@value
 * #DIR_PROPERTY} folder, {@code Natives} checks read-only shared stores for a subfolder matching
 * the exact manifest hash ({@code <platform>-<hash>}): {@code $RETHINKJ_UI_NATIVES_STORE} (if set),
 * {@code /usr/lib/rethinkj-ui/natives}, and {@code $XDG_DATA_HOME/rethinkj-ui/natives} (by default
 * {@code ~/.local/share/rethinkj-ui/natives}). When the exact hash and file sizes match, processes
 * share the same library files in the OS page cache without version conflicts. If the dynamic
 * linker rejects the first library loaded from a store, {@code Natives} ignores the stores and
 * falls back to {@value #DIR_PROPERTY} or the cache.
 *
 * <p>Loaded libraries stay loaded for the life of the process. Nothing is read or loaded before
 * the first {@link #lookup}, so rendering without a window never touches a library. Every failure
 * is an {@link UnsatisfiedLinkError} whose message says what is wrong and what to do.
 */
public final class Natives {

  public static final String DIR_PROPERTY = "rethinkj.ui.natives.dir";
  public static final String CACHE_PROPERTY = "rethinkj.ui.natives.cache";
  public static final String STORE_ENV = "RETHINKJ_UI_NATIVES_STORE";

  static final String RESOURCES = "META-INF/rethinkj-ui/natives/";
  static final String MANIFEST = "manifest.txt";
  static final List<String> PLATFORMS = List.of("windows-x64", "linux-x64");
  private static final Path LINUX_SYSTEM_STORE = Path.of("/usr/lib/rethinkj-ui/natives");

  /**
   * {@code void *dlopen(const char *file, int mode)}, {@code char *dlerror(void)} and {@code int
   * dlclose(void *handle)}.
   */
  private static final FunctionDescriptor DLOPEN =
      FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT);

  private static final FunctionDescriptor DLERROR = FunctionDescriptor.of(ADDRESS);
  private static final FunctionDescriptor DLCLOSE = FunctionDescriptor.of(JAVA_INT, ADDRESS);
  private static final int RTLD_LAZY = 1;

  private static Natives system;

  private final String osName;
  private final String osArch;
  private final String platform;
  private final Path dir;
  private final Path cache;
  private final List<Path> stores;
  private final ClassLoader resources;

  private final Map<String, SymbolLookup> loaded = new HashMap<>();
  private Manifest manifest;
  private Path folder;
  private boolean fromStore;
  private boolean storesRejected;

  /**
   * @param dir the folder to load from instead of the class path, or null
   * @param cache the cache folder to unpack into, or null if there is none
   * @param resources where to find the natives module
   */
  Natives(String osName, String osArch, Path dir, Path cache, ClassLoader resources) {
    this(osName, osArch, dir, cache, List.of(), resources);
  }

  /**
   * @param dir the folder to load from instead of the class path, or null
   * @param cache the cache folder to unpack into, or null if there is none
   * @param stores read-only content-addressed shared store roots checked by manifest hash
   * @param resources where to find the natives module
   */
  Natives(
      String osName,
      String osArch,
      Path dir,
      Path cache,
      List<Path> stores,
      ClassLoader resources) {
    this.osName = osName;
    this.osArch = osArch;
    this.platform = platform(osName, osArch);
    this.dir = dir == null ? null : dir.toAbsolutePath();
    this.cache = cache == null ? null : cache.toAbsolutePath();
    this.stores = stores.stream().map(Path::toAbsolutePath).toList();
    this.resources = resources;
  }

  /**
   * Returns the lookup for the library with the given logical name. On first use, this loads it
   * and every library listed before it in the manifest.
   *
   * @throws UnsatisfiedLinkError if the library cannot be found, unpacked or loaded
   */
  public static SymbolLookup lookup(String name) {
    return system().find(name);
  }

  /**
   * Returns the absolute path of the library with the given logical name, without loading it, or
   * null if the manifest does not list it. On first use, this unpacks the libraries as {@link
   * #lookup} does.
   *
   * @throws UnsatisfiedLinkError if the libraries cannot be found or unpacked
   */
  public static Path path(String name) {
    return system().file(name);
  }

  private static synchronized Natives system() {
    if (system == null) {
      String osName = System.getProperty("os.name", "");
      String osArch = System.getProperty("os.arch", "");
      String platform = platform(osName, osArch);
      String home = System.getProperty("user.home");
      Path cache = property(CACHE_PROPERTY);
      if (cache == null) {
        cache = defaultCache(platform, System::getenv, home);
      }
      Path dir = property(DIR_PROPERTY);
      List<Path> stores = defaultStores(platform, System::getenv, home);
      system = new Natives(osName, osArch, dir, cache, stores, Natives.class.getClassLoader());
    }
    return system;
  }

  synchronized SymbolLookup find(String name) {
    SymbolLookup lookup = loaded.get(name);
    if (lookup != null) {
      return lookup;
    }
    Path from = prepare();
    if (manifest.library(name) == null) {
      throw error(
          "There is no native library '" + name + "'. The manifest in " + from + " lists "
              + String.join(", ", manifest.names()) + ".",
          null);
    }
    try {
      loadUntil(from, name);
    } catch (UnsatisfiedLinkError storeError) {
      if (!loaded.isEmpty() || !fromStore) {
        throw storeError;
      }
      storesRejected = true;
      folder = null;
      manifest = null;
      fromStore = false;
      try {
        return find(name);
      } catch (UnsatisfiedLinkError fallbackError) {
        fallbackError.addSuppressed(storeError);
        throw fallbackError;
      }
    }
    return loaded.get(name);
  }

  private void loadUntil(Path from, String name) {
    for (Library library : manifest.libraries()) {
      if (!loaded.containsKey(library.name())) {
        loaded.put(library.name(), load(from.resolve(library.file())));
      }
      if (library.name().equals(name)) {
        break;
      }
    }
  }

  synchronized Path file(String name) {
    Path from = prepare();
    Library library = manifest.library(name);
    return library == null ? null : from.resolve(library.file());
  }

  /** Returns the folder the libraries are loaded from, after unpacking them there if needed. */
  synchronized Path prepare() {
    if (folder != null) {
      return folder;
    }
    if (dir != null) {
      Manifest read = fromFolder();
      Path shared = findShared(read, dir);
      manifest = read;
      fromStore = shared != null;
      folder = shared != null ? shared : dir;
      return folder;
    }
    if (platform == null) {
      throw error(
          "rethinkj UI has no native libraries for " + osName + " on " + osArch
              + "; there are some for " + String.join(" and ", PLATFORMS)
              + ". To use libraries built"
              + " for this system, set -D" + DIR_PROPERTY
              + "=<folder> to a folder that holds them and"
              + " a manifest.txt.",
          null);
    }
    Manifest read = fromClassPath();
    Path shared = findShared(read, null);
    if (shared != null) {
      manifest = read;
      fromStore = true;
      folder = shared;
      return folder;
    }
    if (cache == null) {
      throw error(
          "There is no folder to unpack the native libraries into, because neither"
              + " LOCALAPPDATA, XDG_CACHE_HOME nor user.home is set. Set -D" + CACHE_PROPERTY
              + "=<folder>, or unpack them yourself and set -D" + DIR_PROPERTY + "=<folder>.",
          null);
    }
    Path target = cache.resolve(read.folderName());
    unpack(read, target);
    manifest = read;
    fromStore = false;
    folder = target;
    return folder;
  }

  /**
   * Returns a matching {@code <store>/<platform>-<hash>} folder when a shared store already holds
   * the exact library set described by {@code read}, or {@code null} otherwise.
   */
  private Path findShared(Manifest read, Path referenceDir) {
    if (storesRejected) {
      return null;
    }
    for (Path store : stores) {
      Path candidate = store.resolve(read.folderName());
      if (matchesStoreFolder(candidate, read, referenceDir)) {
        return candidate;
      }
    }
    return null;
  }

  /**
   * Whether {@code candidate} holds the libraries of {@code expected}, each of the size of the one
   * in {@code referenceDir}, or in the natives module if that is null.
   */
  private boolean matchesStoreFolder(Path candidate, Manifest expected, Path referenceDir) {
    Path candidateManifest = candidate.resolve(MANIFEST);
    if (!Files.isRegularFile(candidateManifest)) {
      return false;
    }
    Manifest stored;
    try {
      stored = Manifest.parse(Files.readString(candidateManifest), candidateManifest.toString());
    } catch (IOException | IllegalArgumentException _) {
      return false;
    }
    if (!stored.folderName().equals(expected.folderName())) {
      return false;
    }
    for (Library library : expected.libraries()) {
      long size =
          referenceDir == null ? size(library) : sizeOf(referenceDir.resolve(library.file()));
      // An unknown size (-1) matches nothing, so the cache's unpacking checks the hash instead.
      Path file = candidate.resolve(library.file());
      if (!hasSize(file, size) || !Files.isReadable(file)) {
        return false;
      }
    }
    return true;
  }

  private static long sizeOf(Path file) {
    try {
      return Files.size(file);
    } catch (IOException _) {
      return -1;
    }
  }

  private Manifest fromFolder() {
    Path file = dir.resolve(MANIFEST);
    String hint = " Copy all files under META-INF/rethinkj-ui/natives/<platform>/ in the natives"
        + " JAR into that folder, " + MANIFEST + " included, or unset -D" + DIR_PROPERTY + ".";
    if (!Files.isRegularFile(file)) {
      throw error(
          "-D" + DIR_PROPERTY + " names " + dir + ", which has no " + MANIFEST + "." + hint, null);
    }
    Manifest read;
    try {
      read = Manifest.parse(Files.readString(file), file.toString());
    } catch (IOException e) {
      throw error("Cannot read " + file + ": " + e, e);
    } catch (IllegalArgumentException e) {
      throw error(e.getMessage(), e);
    }
    if (platform != null && !read.platform().equals(platform)) {
      throw error(
          file + " lists libraries for " + read.platform() + ", but this is " + platform + "."
              + hint,
          null);
    }
    for (Library library : read.libraries()) {
      if (!Files.isRegularFile(dir.resolve(library.file()))) {
        throw error(
            dir + " has no " + library.file() + ", which its " + MANIFEST + " lists." + hint, null);
      }
    }
    return read;
  }

  private Manifest fromClassPath() {
    String resource = RESOURCES + platform + "/" + MANIFEST;
    String text;
    try (InputStream in = resources == null ? null : resources.getResourceAsStream(resource)) {
      if (in == null) {
        throw error(
            "No native libraries for " + platform + " on the class path. Add the artifact"
                + " com.rethinkj.ui:" + artifact()
                + ", in the same version as rethinkj-ui-core, to the"
                + " class path (on the module path, also pass --add-modules "
                + "com.rethinkj.ui.natives." + platform.replace('-', '.') + "), or set -D"
                + DIR_PROPERTY + "=<folder> to a folder that holds the libraries and their "
                + MANIFEST + ".",
            null);
      }
      text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw error("Cannot read " + resource + " from " + artifact() + ": " + e, e);
    }
    Manifest read;
    try {
      read = Manifest.parse(text, resource);
    } catch (IllegalArgumentException e) {
      throw error(e.getMessage(), e);
    }
    if (!read.platform().equals(platform)) {
      throw damaged(
          resource + " lists libraries for " + read.platform() + ", not " + platform + ".");
    }
    return read;
  }

  private void unpack(Manifest read, Path target) {
    try {
      Files.createDirectories(target);
    } catch (IOException e) {
      throw notWritable(target, e);
    }
    for (Library library : read.libraries()) {
      Path file = target.resolve(library.file());
      if (hasSize(file, size(library))) {
        continue;
      }
      Path temporary;
      try {
        temporary = Files.createTempFile(target, library.file() + ".", ".tmp");
      } catch (IOException e) {
        throw notWritable(target, e);
      }
      try {
        write(library, temporary, target);
        move(temporary, file, library, target);
      } finally {
        try {
          Files.deleteIfExists(temporary);
        } catch (IOException _) {
          // Left behind; nothing loads a temporary file.
        }
      }
    }
  }

  /** Copies the library from the class path to {@code temporary} and checks its hash. */
  private void write(Library library, Path temporary, Path target) {
    String resource = RESOURCES + platform + "/" + library.file();
    MessageDigest digest = Manifest.sha256();
    try (InputStream in = resources.getResourceAsStream(resource)) {
      if (in == null) {
        throw damaged(resource + " is listed in its " + MANIFEST + " but missing.");
      }
      try (OutputStream out = Files.newOutputStream(temporary)) {
        byte[] buffer = new byte[1 << 16];
        for (int n; (n = in.read(buffer)) > 0; ) {
          digest.update(buffer, 0, n);
          out.write(buffer, 0, n);
        }
      }
    } catch (IOException e) {
      throw notWritable(target, e);
    }
    String actual = HexFormat.of().formatHex(digest.digest());
    if (!actual.equals(library.sha256())) {
      throw damaged(resource + " has the SHA-256 " + actual + ", but its " + MANIFEST + " says "
          + library.sha256() + ".");
    }
  }

  /** Moves {@code temporary} to {@code file} in one step, replacing a file of another size. */
  private static void move(Path temporary, Path file, Library library, Path target) {
    for (int attempt = 1; ; attempt++) {
      try {
        // Replaces an existing file, on Windows as well as on Linux.
        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        return;
      } catch (IOException e) {
        // Another process may have put the same file there first and loaded it, which on Windows
        // keeps it from being replaced. A virus scanner may hold either file for a moment.
        if (hasHash(file, library.sha256())) {
          return;
        }
        if (attempt == 5) {
          throw error(
              "Cannot replace " + file + ", which differs from the one in the natives"
                  + " module: " + e
                  + ". Another program may be using it. Close the programs that use"
                  + " rethinkj UI and delete " + target + ".",
              e);
        }
      }
      try {
        Thread.sleep(20L * attempt);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw error("Interrupted while unpacking " + file, e);
      }
    }
  }

  private SymbolLookup load(Path file) {
    if (osName.startsWith("Windows")) {
      return Kernel32.load(file);
    }
    try {
      return SymbolLookup.libraryLookup(file, Arena.global());
    } catch (IllegalArgumentException e) {
      if (!osName.equals("Linux")) {
        throw error(
            "Cannot load " + file + ": " + e.getMessage() + ". The file may be damaged, or"
                + " the system lacks a library it needs.",
            e);
      }
      String reason = dlerror(file);
      throw error(
          "Cannot load " + file + ": " + e.getMessage()
              + (reason == null ? "" : " (" + reason + ")")
              + ". The file may be damaged, the system"
              + " may lack a library it needs or have an older glibc than it needs, or the folder may"
              + " be on a file system mounted noexec; then choose another with -D" + CACHE_PROPERTY
              + "=<folder>, or unpack the libraries yourself and set -D" + DIR_PROPERTY
              + "=<folder>.",
          e);
    }
  }

  /**
   * Why the dynamic linker of Linux cannot load {@code file}, such as a glibc version it lacks;
   * the JDK's message leaves that out. Null if it does not say.
   */
  private static String dlerror(Path file) {
    Linker linker = Linker.nativeLinker();
    SymbolLookup libc = linker.defaultLookup();
    try (Arena arena = Arena.ofConfined()) {
      MethodHandle dlopen = linker.downcallHandle(libc.findOrThrow("dlopen"), DLOPEN);
      MethodHandle dlerror = linker.downcallHandle(libc.findOrThrow("dlerror"), DLERROR);
      MemorySegment handle =
          (MemorySegment) dlopen.invokeExact(arena.allocateFrom(file.toString()), RTLD_LAZY);
      if (!handle.equals(MemorySegment.NULL)) {
        // Loaded this time, so nothing to report; unload it so a fallback copy is not mapped twice.
        int _ =
            (int) linker.downcallHandle(libc.findOrThrow("dlclose"), DLCLOSE).invokeExact(handle);
        return null;
      }
      MemorySegment message = (MemorySegment) dlerror.invokeExact();
      if (message.equals(MemorySegment.NULL)) {
        return null;
      }
      return message.reinterpret(Integer.MAX_VALUE).getString(0);
    } catch (Throwable _) {
      return null; // only for the message
    }
  }

  /**
   * Loads libraries on Windows with {@code LoadLibraryExW}, which takes the path in UTF-16, and
   * finds their symbols with {@code GetProcAddress}. {@code SymbolLookup.libraryLookup(Path, ...)}
   * hands the path to Windows in the ANSI code page, which cannot name every folder: under code
   * page 1252 it failed for a cache in a folder named in Japanese, as a user profile can be, where
   * the files were in place.
   */
  private static final class Kernel32 {

    /** {@code HMODULE LoadLibraryExW(LPCWSTR lpLibFileName, HANDLE hFile, DWORD dwFlags)}. */
    static final FunctionDescriptor LOAD_LIBRARY_EX_W =
        FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_INT);

    /** {@code FARPROC GetProcAddress(HMODULE hModule, LPCSTR lpProcName)}. */
    static final FunctionDescriptor GET_PROC_ADDRESS =
        FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS);

    /**
     * {@code DWORD FormatMessageW(DWORD dwFlags, LPCVOID lpSource, DWORD dwMessageId, DWORD
     * dwLanguageId, LPWSTR lpBuffer, DWORD nSize, va_list *Arguments)}.
     */
    static final FunctionDescriptor FORMAT_MESSAGE_W = FunctionDescriptor.of(
        JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS);

    private static final int FORMAT_MESSAGE_IGNORE_INSERTS = 0x200;
    private static final int FORMAT_MESSAGE_FROM_SYSTEM = 0x1000;
    private static final int MESSAGE_CHARS = 512;

    /** The error {@code LoadLibraryExW} leaves, taken right after the call. */
    private static final Linker.Option LAST_ERROR = Linker.Option.captureCallState("GetLastError");

    private static final VarHandle ERROR = Linker.Option.captureStateLayout()
        .varHandle(MemoryLayout.PathElement.groupElement("GetLastError"));

    private static final MethodHandle LOAD_LIBRARY;
    private static final MethodHandle GET_PROC;
    private static final MethodHandle FORMAT_MESSAGE;

    static {
      // A name without a path: Windows takes the loaded system library.
      SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());
      Linker linker = Linker.nativeLinker();
      LOAD_LIBRARY = linker.downcallHandle(
          kernel32.findOrThrow("LoadLibraryExW"), LOAD_LIBRARY_EX_W, LAST_ERROR);
      GET_PROC = linker.downcallHandle(kernel32.findOrThrow("GetProcAddress"), GET_PROC_ADDRESS);
      FORMAT_MESSAGE =
          linker.downcallHandle(kernel32.findOrThrow("FormatMessageW"), FORMAT_MESSAGE_W);
    }

    private Kernel32() {}

    /** Loads {@code file} for the life of the process, with the system's search for what it needs. */
    static SymbolLookup load(Path file) {
      MemorySegment module;
      int code;
      try (Arena arena = Arena.ofConfined()) {
        MemorySegment state = arena.allocate(Linker.Option.captureStateLayout());
        // Ends in a null character, two zero bytes.
        MemorySegment path = arena.allocateFrom(file.toString(), StandardCharsets.UTF_16LE);
        module = (MemorySegment) LOAD_LIBRARY.invokeExact(state, path, MemorySegment.NULL, 0);
        code = (int) ERROR.get(state, 0L);
      } catch (Throwable t) {
        throw error("Cannot load " + file + ": " + t, t);
      }
      if (module.equals(MemorySegment.NULL)) {
        throw error(
            "Cannot load " + file + ": Windows error " + code + reason(code)
                + ". The file may be damaged, or the system lacks a library it needs.",
            null);
      }
      return name -> {
        try (Arena arena = Arena.ofConfined()) {
          MemorySegment symbol = (MemorySegment)
              GET_PROC.invokeExact(module, arena.allocateFrom(name, StandardCharsets.US_ASCII));
          return symbol.equals(MemorySegment.NULL) ? Optional.empty() : Optional.of(symbol);
        } catch (Throwable t) {
          throw new IllegalStateException("GetProcAddress failed for " + name, t);
        }
      };
    }

    /** The system's text for an error, such as " (The specified module could not be found.)". */
    private static String reason(int code) {
      try (Arena arena = Arena.ofConfined()) {
        MemorySegment buffer = arena.allocate(JAVA_CHAR, MESSAGE_CHARS);
        int chars = (int) FORMAT_MESSAGE.invokeExact(
            FORMAT_MESSAGE_FROM_SYSTEM | FORMAT_MESSAGE_IGNORE_INSERTS,
            MemorySegment.NULL,
            code,
            0,
            buffer,
            MESSAGE_CHARS,
            MemorySegment.NULL);
        if (chars <= 0) {
          return "";
        }
        return " (" + new String(buffer.asSlice(0, 2L * chars).toArray(JAVA_CHAR)).strip() + ")";
      } catch (Throwable _) {
        return ""; // only for the message
      }
    }
  }

  /**
   * The size of the library in the natives module, or -1 if unknown. For an entry of a JAR it comes
   * from the JAR's directory, so no data is read.
   */
  private long size(Library library) {
    URL url = resources.getResource(RESOURCES + platform + "/" + library.file());
    if (url == null) {
      return -1;
    }
    try {
      URLConnection connection = url.openConnection();
      // Opening the stream reads nothing yet; closing it frees what a file: URL holds open.
      try (var _ = connection.getInputStream()) {
        return connection.getContentLengthLong();
      }
    } catch (IOException _) {
      return -1;
    }
  }

  private static boolean hasSize(Path file, long size) {
    try {
      return size >= 0 && Files.isRegularFile(file) && Files.size(file) == size;
    } catch (IOException _) {
      return false;
    }
  }

  private static boolean hasHash(Path file, String sha256) {
    if (!Files.isRegularFile(file)) {
      return false;
    }
    MessageDigest digest = Manifest.sha256();
    try (InputStream in = Files.newInputStream(file)) {
      byte[] buffer = new byte[1 << 16];
      for (int n; (n = in.read(buffer)) > 0; ) {
        digest.update(buffer, 0, n);
      }
    } catch (IOException _) {
      return false;
    }
    return HexFormat.of().formatHex(digest.digest()).equals(sha256);
  }

  /** {@code windows-x64} or {@code linux-x64}, or null on any other system. */
  static String platform(String osName, String osArch) {
    String os = osName.startsWith("Windows") ? "windows" : osName.equals("Linux") ? "linux" : null;
    String arch = switch (osArch) {
      case "amd64", "x86_64" -> "x64";
      default -> null;
    };
    return os == null || arch == null ? null : os + "-" + arch;
  }

  /**
   * The cache folder of the platform: {@code %LOCALAPPDATA%\rethinkj-ui\natives} on Windows, {@code
   * $XDG_CACHE_HOME/rethinkj-ui/natives} or {@code ~/.cache/rethinkj-ui/natives} on Linux, or null
   * if none can be found.
   */
  static Path defaultCache(String platform, UnaryOperator<String> env, String userHome) {
    if (platform == null) {
      return null;
    }
    Path home = absolute(userHome);
    Path base;
    if (platform.startsWith("windows-")) {
      base = absolute(env.apply("LOCALAPPDATA"));
      if (base == null && home != null) {
        base = home.resolve("AppData").resolve("Local");
      }
    } else {
      // The XDG base directory specification says to ignore a relative path.
      base = absolute(env.apply("XDG_CACHE_HOME"));
      if (base == null && home != null) {
        base = home.resolve(".cache");
      }
    }
    return base == null ? null : base.resolve("rethinkj-ui").resolve("natives");
  }

  /**
   * Read-only shared store roots checked by exact manifest hash before unpacking or loading a
   * packaged app's private copy, on Linux only: {@value #STORE_ENV}, {@code
   * /usr/lib/rethinkj-ui/natives}, and {@code $XDG_DATA_HOME/rethinkj-ui/natives} (or {@code
   * ~/.local/share/rethinkj-ui/natives}).
   */
  static List<Path> defaultStores(String platform, UnaryOperator<String> env, String userHome) {
    if (platform == null || !platform.startsWith("linux-")) {
      return List.of();
    }
    Set<Path> result = new LinkedHashSet<>();
    String envStore = env.apply(STORE_ENV);
    if (envStore != null && !envStore.isBlank()) {
      try {
        // Unlike an XDG variable, a relative value is meant against the working folder.
        result.add(Path.of(envStore).toAbsolutePath());
      } catch (InvalidPathException _) {
        // Not a path; the other stores still apply.
      }
    }
    result.add(LINUX_SYSTEM_STORE);
    // The XDG base directory specification says to ignore a relative path.
    Path dataHome = absolute(env.apply("XDG_DATA_HOME"));
    Path home = absolute(userHome);
    if (dataHome == null && home != null) {
      dataHome = home.resolve(".local").resolve("share");
    }
    if (dataHome != null) {
      result.add(dataHome.resolve("rethinkj-ui").resolve("natives"));
    }
    return List.copyOf(result);
  }

  private static Path absolute(String path) {
    if (path == null || path.isBlank()) {
      return null;
    }
    try {
      Path result = Path.of(path);
      return result.isAbsolute() ? result : null;
    } catch (InvalidPathException _) {
      return null;
    }
  }

  private static Path property(String name) {
    String value = System.getProperty(name);
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return Path.of(value);
    } catch (InvalidPathException e) {
      throw error("-D" + name + "=" + value + " is not a valid path: " + e.getMessage(), e);
    }
  }

  private String artifact() {
    return "rethinkj-ui-natives-" + platform;
  }

  private UnsatisfiedLinkError damaged(String what) {
    return error(
        "The natives module " + artifact() + " is damaged: " + what
            + " Delete the JAR from the Maven or Gradle cache and build again.",
        null);
  }

  private static UnsatisfiedLinkError notWritable(Path target, IOException e) {
    return error(
        "Cannot unpack the native libraries into " + target + ": " + e + ". Make that"
            + " folder writable, choose another one with -D" + CACHE_PROPERTY
            + "=<folder>, or unpack"
            + " them yourself and set -D" + DIR_PROPERTY + "=<folder>.",
        e);
  }

  private static UnsatisfiedLinkError error(String message, Throwable cause) {
    UnsatisfiedLinkError error = new UnsatisfiedLinkError(message);
    if (cause != null) {
      error.initCause(cause);
    }
    return error;
  }
}
