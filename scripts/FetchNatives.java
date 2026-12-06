import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Fetches the native libraries of a natives module, so that the module can package them.
 *
 * <p>Usage: {@code java scripts/FetchNatives.java <module-folder>}, for example {@code java
 * scripts/FetchNatives.java natives-windows-x64}. The module's build runs it by itself.
 *
 * <p>It reads {@code <module-folder>/natives.properties}, which pins each library: its version,
 * the URL of the archive it comes from, the SHA-256 of that archive and the library's path inside
 * it. It downloads each archive into {@code fetched/archives/}, unless one with the pinned hash is
 * already there, unpacks the libraries into {@code
 * fetched/resources/META-INF/rethinkj-ui/natives/<platform>/} and writes {@code manifest.txt}
 * beside them. When {@code fetched/} already matches {@code natives.properties}, it does nothing.
 *
 * <p>A library with a {@code <name>.cmake} or {@code <name>.cargo} line comes from a source archive
 * instead: the tool builds it in {@code fetched/builds/<name>/}, with those options, and takes the
 * entry from the build folder. A source library may also declare a pinned {@code
 * <name>.overlay.*} archive to unpack into a subfolder of the source tree (for example a Git
 * submodule that GitHub's commit archive omits). A build is reused while the archive, the options,
 * the overlay, the entry and any build dependencies stay the same. A source archive may also be a
 * {@code .tar.xz} file, which {@code tar} unpacks.
 *
 * <p>Optional {@code dependencies} are built from source in order and installed into a shared
 * prefix {@code fetched/builds/prefix/}, which later cmake builds receive as {@code
 * CMAKE_PREFIX_PATH}. They are not packaged on their own and do not appear in {@code manifest.txt}.
 *
 * <p>For Linux, the build uses make and needs cmake, make, a C compiler and pkg-config, and fails
 * with what to install when one is missing; a library in C++ needs a C++ compiler too. For
 * Windows, it uses Visual Studio's compiler and finds its tools without the PATH; {@link
 * WindowsTools} says how.
 *
 * <p>The manifest lists the libraries in load order with their versions and SHA-256 hashes. A
 * library built from source gets a {@code built <name> <archive sha256>} line as well: its own
 * hash differs from machine to machine and is pinned nowhere. {@code
 * com.rethinkj.ui.natives.Manifest} in core reads the manifest and ignores that line.
 *
 * <p>Needs only a JDK 25 and runs the same on Windows and Linux. A library is built from source
 * only on the platform it is for.
 */
final class FetchNatives {

  private static final String RESOURCES = "META-INF/rethinkj-ui/natives/";
  private static final String MANIFEST = "manifest.txt";
  private static final String FORMAT = "rethinkj-ui-natives 1";

  private static final Pattern PLATFORM = Pattern.compile("[a-z0-9]+-[a-z0-9]+");
  private static final Pattern NAME = Pattern.compile("[a-z0-9_]+");
  private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9._+-]+");
  private static final Pattern ENTRY = Pattern.compile("([A-Za-z0-9._+-]+/)*[A-Za-z0-9._+-]+");
  private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
  private static final Pattern CMAKE_OPTION = Pattern.compile("-D[A-Za-z0-9_]+=[A-Za-z0-9._+-]*");
  private static final Pattern CARGO_OPTION = Pattern.compile("--?[A-Za-z0-9_=-]+");
  // How SDL's cmake reports an option: "--   SDL_X11   (Wanted: ON): OFF".
  private static final Pattern CMAKE_RESULT =
      Pattern.compile("--\\s+(\\S+)\\s+\\(Wanted: ON\\): (\\S+)");

  /** A pinned archive unpacked into a subfolder of a source tree before building. */
  record Overlay(String path, URI archive, String archiveSha256) {
    String archiveName() {
      String p = archive.getPath();
      return p.substring(p.lastIndexOf('/') + 1);
    }
  }

  /**
   * {@code cmake} and {@code cargo} are both null for a release archive; otherwise one holds the
   * options to build the source with.
   */
  record Library(
      String name,
      String version,
      URI archive,
      String archiveSha256,
      String entry,
      List<String> cmake,
      List<String> cargo,
      Overlay overlay) {

    boolean built() {
      return cmake != null || cargo != null;
    }

    String file() {
      return entry.substring(entry.lastIndexOf('/') + 1);
    }

    String archiveName() {
      String path = archive.getPath();
      return path.substring(path.lastIndexOf('/') + 1);
    }
  }

  /** A failure whose message says what to do about it. */
  static final class Failure extends Exception {
    Failure(String message) {
      super(message);
    }
  }

  private static HttpClient client;

  public static void main(String[] args) throws IOException, InterruptedException {
    if (args.length != 1) {
      System.err.println("Usage: java scripts/FetchNatives.java <module-folder>");
      System.exit(2);
    }
    // Lets the HTTP client use the proxy configured in the operating system.
    if (System.getProperty("java.net.useSystemProxies") == null) {
      System.setProperty("java.net.useSystemProxies", "true");
    }
    try {
      fetch(Path.of(args[0]).toAbsolutePath().normalize());
    } catch (Failure e) {
      System.err.println();
      System.err.println(e.getMessage());
      System.err.println();
      System.exit(1);
    }
  }

  static void fetch(Path module) throws IOException, InterruptedException, Failure {
    String label = module.getFileName().toString();
    Path config = module.resolve("natives.properties");
    if (!Files.isRegularFile(config)) {
      throw new Failure(config + " does not exist. Pass the folder of a natives module, such as"
          + " natives-windows-x64.");
    }
    byte[] configBytes = Files.readAllBytes(config);
    Properties properties = new Properties();
    properties.load(new StringReader(new String(configBytes, StandardCharsets.UTF_8)));

    String platform = value(properties, config, "platform", PLATFORM);
    List<Library> dependencies = parseLibraries(properties, config, "dependencies", false);
    List<Library> libraries = parseLibraries(properties, config, "libraries", true);

    Path fetched = module.resolve("fetched");
    Path resources = fetched.resolve("resources");
    Path folder = resources.resolve(RESOURCES + platform);
    // The hash of the natives.properties that fetched/ was made from.
    Path stamp = fetched.resolve("natives.properties.sha256");
    String source = hex(digest().digest(configBytes));
    if (upToDate(stamp, source, folder, libraries)) {
      System.out.println(label + ": native libraries are up to date");
      return;
    }

    Path archives = fetched.resolve("archives");
    Files.createDirectories(archives);
    for (Library dependency : dependencies) {
      download(
          label,
          dependency.archive(),
          dependency.archiveName(),
          dependency.archiveSha256(),
          archives);
    }
    for (Library library : libraries) {
      download(label, library.archive(), library.archiveName(), library.archiveSha256(), archives);
      if (library.overlay() != null) {
        Overlay overlay = library.overlay();
        download(
            label, overlay.archive(), overlay.archiveName(), overlay.archiveSha256(), archives);
      }
    }

    Path builds = fetched.resolve("builds");
    Path prefix = null;
    String prefixInputs = "";
    if (!dependencies.isEmpty()) {
      prefix = builds.resolve("prefix");
      prefixInputs =
          buildDependencies(label, config, platform, dependencies, archives, builds, prefix);
    }

    Path staging = Files.createTempDirectory(fetched, "resources-");
    try {
      Path out = staging.resolve(RESOURCES + platform);
      Files.createDirectories(out);
      StringBuilder manifest = new StringBuilder()
          .append("# The native libraries for ")
          .append(platform)
          .append(", in load order.\n")
          .append("# library <name> <version> <file> <sha256>\n");
      if (libraries.stream().anyMatch(Library::built)) {
        manifest.append("# built <name> <sha256 of the source archive>: built from source by the"
            + " machine that wrote\n# this file, so the library's own hash is pinned nowhere.\n");
      }
      manifest.append(FORMAT).append('\n').append("platform ").append(platform).append('\n');
      for (Library library : libraries) {
        Path file = out.resolve(library.file());
        Path archive = archives.resolve(library.archiveName());
        if (library.built()) {
          Files.copy(
              build(label, config, platform, library, archives, builds, prefix, prefixInputs),
              file);
        } else {
          try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry entry = entry(zip, library.entry());
            if (entry == null || entry.isDirectory()) {
              throw new Failure(config + ": " + library.archiveName() + " has no file "
                  + library.entry() + ". Correct " + library.name() + ".entry.");
            }
            try (InputStream in = zip.getInputStream(entry)) {
              Files.copy(in, file);
            }
          }
        }
        String soname = soname(file);
        if (soname != null && !soname.equals(library.file())) {
          throw new Failure(config + ": " + library.file() + " has the SONAME " + soname
              + ". Correct " + library.name() + ".entry so that its file name is " + soname
              + "; a library that needs it looks for that name.");
        }
        String sha256 = sha256(file);
        manifest
            .append("library ")
            .append(library.name())
            .append(' ')
            .append(library.version())
            .append(' ')
            .append(library.file())
            .append(' ')
            .append(sha256)
            .append('\n');
        if (library.built()) {
          manifest
              .append("built ")
              .append(library.name())
              .append(' ')
              .append(library.archiveSha256())
              .append('\n');
        }
        System.out.printf(
            Locale.ROOT,
            "%s: %s %s, %s, %,d bytes, sha256 %s%n",
            label,
            library.name(),
            library.version(),
            library.file(),
            Files.size(file),
            sha256);
      }
      Files.writeString(out.resolve(MANIFEST), manifest);

      Files.deleteIfExists(stamp);
      deleteTree(resources);
      Files.move(staging, resources);
      staging = null;
      Files.writeString(stamp, source + "\n");
    } finally {
      if (staging != null) {
        deleteTree(staging);
      }
    }
  }

  private static boolean upToDate(Path stamp, String source, Path folder, List<Library> libraries)
      throws IOException {
    Path manifest = folder.resolve(MANIFEST);
    if (!Files.isRegularFile(stamp)
        || !Files.readString(stamp).trim().equals(source)
        || !Files.isRegularFile(manifest)) {
      return false;
    }
    Map<String, String> hashes = new HashMap<>();
    for (String line : Files.readAllLines(manifest)) {
      String[] fields = line.trim().split("\\s+");
      if (fields.length == 5 && fields[0].equals("library")) {
        hashes.put(fields[3], fields[4]);
      }
    }
    for (Library library : libraries) {
      Path file = folder.resolve(library.file());
      String hash = hashes.get(library.file());
      if (hash == null || !Files.isRegularFile(file) || !hash.equals(sha256(file))) {
        return false;
      }
    }
    return true;
  }

  private static void download(
      String label, URI archiveUri, String archiveName, String expectedSha256, Path archives)
      throws IOException, InterruptedException, Failure {
    Path archive = archives.resolve(archiveName);
    if (Files.isRegularFile(archive)) {
      if (sha256(archive).equals(expectedSha256)) {
        return;
      }
      System.out.println(label + ": " + archive + " lacks the pinned SHA-256, replacing it");
    }
    System.out.println(label + ": downloading " + archiveUri);
    Path part = Files.createTempFile(archives, archiveName + ".", ".part");
    try {
      HttpRequest request = HttpRequest.newBuilder(archiveUri)
          .timeout(Duration.ofMinutes(2))
          .header("User-Agent", "FetchNatives")
          .build();
      // GitHub's download servers fail now and then with a 5xx status; those are tried again.
      for (int attempt = 1; ; attempt++) {
        String failure;
        try {
          HttpResponse<Path> response = client()
              .send(
                  request,
                  HttpResponse.BodyHandlers.ofFile(
                      part, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING));
          if (response.statusCode() == 200) {
            break;
          }
          failure = "HTTP status " + response.statusCode() + " from " + response.uri();
          if (response.statusCode() < 500) {
            throw cannotDownload(label, archiveUri, archive, failure);
          }
        } catch (IOException e) {
          failure = describe(e);
        }
        if (attempt == 3) {
          throw cannotDownload(label, archiveUri, archive, failure);
        }
        System.out.println(label + ": " + failure + ", trying again");
        Thread.sleep(attempt * 2000L);
      }
      String actual = sha256(part);
      if (!actual.equals(expectedSha256)) {
        throw new Failure(label + ": the archive downloaded from " + archiveUri + "\n"
            + "has the SHA-256 " + actual + ",\n"
            + "but natives.properties pins " + expectedSha256 + ".\n"
            + "Either the download was damaged, then build again, or the release was replaced."
            + " Change the pinned value only after checking the new archive.");
      }
      Files.move(part, archive, StandardCopyOption.ATOMIC_MOVE);
    } finally {
      Files.deleteIfExists(part);
    }
  }

  private static List<Library> parseLibraries(
      Properties properties, Path config, String key, boolean packaged) throws Failure {
    String raw = properties.getProperty(key);
    if (!packaged && (raw == null || raw.isBlank())) {
      return List.of();
    }
    List<Library> result = new ArrayList<>();
    for (String name : value(properties, config, key, null).split("\\s+")) {
      if (!NAME.matcher(name).matches()) {
        throw new Failure(config + ": '" + name + "' in " + key + " is not a library name"
            + " (lower-case letters, digits and _).");
      }
      List<String> cmake = null;
      List<String> cargo = null;
      boolean hasCmake = properties.getProperty(name + ".cmake") != null;
      boolean hasCargo = properties.getProperty(name + ".cargo") != null;
      if (hasCmake && hasCargo) {
        throw new Failure(
            config + ": '" + name + "' cannot set both " + name + ".cmake and " + name + ".cargo.");
      }
      if (hasCargo) {
        if (!packaged) {
          throw new Failure(
              config + ": build dependency '" + name + "' cannot use " + name + ".cargo.");
        }
        cargo = List.of(value(properties, config, name + ".cargo", null).split("\\s+"));
        for (String option : cargo) {
          if (!CARGO_OPTION.matcher(option).matches()) {
            throw new Failure(
                config + ": '" + option + "' in " + name + ".cargo is not a cargo option.");
          }
        }
      } else if (hasCmake || !packaged) {
        cmake = List.of(value(properties, config, name + ".cmake", null).split("\\s+"));
        for (String option : cmake) {
          if (!CMAKE_OPTION.matcher(option).matches()) {
            throw new Failure(config + ": '" + option + "' in " + name + ".cmake is not an option"
                + " -D<name>=<value>.");
          }
        }
      }
      boolean source = cmake != null || cargo != null;
      Overlay overlay = null;
      if (properties.getProperty(name + ".overlay.path") != null
          || properties.getProperty(name + ".overlay.archive") != null
          || properties.getProperty(name + ".overlay.archive.sha256") != null) {
        if (!source) {
          throw new Failure(config + ": '" + name + "' sets an overlay without " + name
              + ".cmake or " + name + ".cargo.");
        }
        String overlayPath = value(properties, config, name + ".overlay.path", ENTRY);
        URI overlayArchive = uri(
            config,
            name + ".overlay.archive",
            value(properties, config, name + ".overlay.archive", null),
            true);
        String overlaySha = value(properties, config, name + ".overlay.archive.sha256", SHA256);
        overlay = new Overlay(overlayPath, overlayArchive, overlaySha);
      }
      String entry = null;
      if (packaged) {
        entry = value(properties, config, name + ".entry", ENTRY);
      } else if (properties.getProperty(name + ".entry") != null) {
        throw new Failure(
            config + ": build dependency '" + name + "' must not set " + name + ".entry.");
      }
      Library library = new Library(
          name,
          value(properties, config, name + ".version", TOKEN),
          uri(
              config,
              name + ".archive",
              value(properties, config, name + ".archive", null),
              source),
          value(properties, config, name + ".archive.sha256", SHA256),
          entry,
          cmake,
          cargo,
          overlay);
      if (packaged && library.file().equals(MANIFEST)) {
        throw new Failure(config + ": a library cannot be called " + MANIFEST + ".");
      }
      result.add(library);
    }
    return result;
  }

  /**
   * Builds and installs all build-only dependencies into {@code prefix}. Reuses {@code prefix}
   * while their archives and cmake options stay the same.
   */
  private static String buildDependencies(
      String label,
      Path config,
      String platform,
      List<Library> dependencies,
      Path archives,
      Path builds,
      Path prefix)
      throws IOException, InterruptedException, Failure {
    StringBuilder inputs = new StringBuilder();
    for (Library dependency : dependencies) {
      inputs
          .append(dependency.name())
          .append('\n')
          .append(dependency.archiveSha256())
          .append('\n')
          .append(String.join(" ", dependency.cmake()))
          .append('\n');
    }
    String expected = inputs.toString();
    Path stamp = prefix.resolve("inputs.txt");
    if (Files.isRegularFile(stamp) && Files.readString(stamp).equals(expected)) {
      System.out.println(label + ": build dependencies are already built");
      return expected;
    }
    deleteTree(prefix);
    Files.createDirectories(prefix);
    for (Library dependency : dependencies) {
      buildFromSource(
          label,
          config,
          platform,
          dependency,
          archives.resolve(dependency.archiveName()),
          builds,
          prefix,
          true);
    }
    Files.writeString(stamp, expected);
    return expected;
  }

  /**
   * Builds the library from its source archive (with cmake or cargo) in {@code builds/<name>/} and
   * returns the built file. A build of the same archive, options, overlay, entry and dependencies
   * is reused.
   */
  private static Path build(
      String label,
      Path config,
      String platform,
      Library library,
      Path archives,
      Path builds,
      Path prefix,
      String prefixInputs)
      throws IOException, InterruptedException, Failure {
    Path work = builds.resolve(library.name());
    Path built = work.resolve(library.file());
    Path stamp = work.resolve("inputs.txt");
    String overlayInput = library.overlay() == null
        ? ""
        : library.overlay().path() + "=" + library.overlay().archiveSha256() + "\n";
    String inputs = library.cargo() != null
        ? library.archiveSha256() + "\n" + String.join(" ", library.cargo()) + "\n"
            + library.version() + "\n" + library.entry() + "\n" + overlayInput
        : library.archiveSha256() + "\n" + String.join(" ", library.cmake()) + "\n"
            + library.entry() + "\n" + overlayInput + prefixInputs;
    if (Files.isRegularFile(built)
        && Files.isRegularFile(stamp)
        && Files.readString(stamp).equals(inputs)) {
      System.out.println(label + ": " + library.name() + " is already built");
      return built;
    }
    if (library.cargo() != null) {
      buildWithCargo(label, config, platform, library, archives, builds);
    } else {
      buildFromSource(
          label,
          config,
          platform,
          library,
          archives.resolve(library.archiveName()),
          builds,
          prefix,
          false);
    }
    Files.writeString(stamp, inputs);
    return built;
  }

  /**
   * Builds a Rust library from its source archive with Cargo in {@code builds/<name>/}. On Windows,
   * runs in Visual Studio's x64 developer environment so {@code link.exe} and the Windows SDK are
   * available, and locates {@code cargo.exe} and {@code libclang.dll} when not already on PATH or
   * in {@code LIBCLANG_PATH}.
   */
  private static void buildWithCargo(
      String label, Path config, String platform, Library library, Path archives, Path builds)
      throws IOException, InterruptedException, Failure {
    Path work = builds.resolve(library.name());
    WindowsTools windows = null;
    Map<String, String> env = null;
    String cargoExecutable = "cargo";
    if (platform.startsWith("windows-")) {
      windows = WindowsTools.find(label, library);
      env = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      env.putAll(windows.environment());
      Path cargo = WindowsTools.cargo(label, library, env);
      cargoExecutable = cargo.toString();
      WindowsTools.ensureLibclang(env);
    } else {
      require(
          label, library, "cargo", "Rust and Cargo 1.87 or later", "cargo (or https://rustup.rs)");
      env = new HashMap<>(System.getenv());
      ensureLinuxBindgenHeaders(env);
    }
    if (library.name().equals("wgpu_native")) {
      env.put("WGPU_NATIVE_VERSION", library.version());
    }

    deleteTree(work);
    Path source = Files.createDirectories(work.resolve("source"));
    Path tree = work.resolve("build");
    Path log = work.resolve("build.log");
    long start = System.nanoTime();
    System.out.println(label + ": building " + library.name() + " " + library.version() + " from "
        + library.archiveName() + ", log in " + log);
    Path archive = archives.resolve(library.archiveName());
    unpack(label, library, archive, source, log, windows);
    Path root = singleRoot(source, "Cargo.toml");
    if (library.overlay() != null) {
      Overlay overlay = library.overlay();
      Path overlayTemp = Files.createDirectories(work.resolve("overlay"));
      unpack(label, library, archives.resolve(overlay.archiveName()), overlayTemp, log, windows);
      Path overlayRoot = singleRoot(overlayTemp, null);
      Path target = root.resolve(overlay.path()).normalize();
      if (!target.startsWith(root) || target.equals(root)) {
        throw new Failure(config + ": " + library.name() + ".overlay.path escapes source root.");
      }
      deleteTree(target);
      Files.createDirectories(target.getParent());
      Files.move(overlayRoot, target);
      deleteTree(overlayTemp);
    }

    List<String> command = new ArrayList<>();
    command.add(cargoExecutable);
    command.add("build");
    command.add("--manifest-path");
    command.add(root.resolve("Cargo.toml").toString());
    command.add("--target-dir");
    command.add(tree.toString());
    command.addAll(library.cargo());
    run(label, library, command, log, env, windows != null);

    Path entry = tree.resolve(library.entry());
    if (!Files.isRegularFile(entry)) {
      throw new Failure(config + ": the build of " + library.name() + " made no file "
          + library.entry() + ". Correct " + library.name() + ".entry.");
    }
    Files.copy(entry, work.resolve(library.file()));
    deleteTree(source);
    deleteTree(tree);
    System.out.printf(
        Locale.ROOT,
        "%s: built %s in %d s%n",
        label,
        library.name(),
        (System.nanoTime() - start) / 1_000_000_000L);
  }

  /**
   * When only the {@code libclang} runtime library is installed on Linux (without {@code
   * libclang-dev} / Clang's resource headers), bindgen cannot find {@code stddef.h}. Point it at
   * the C compiler's builtin include folder as a fallback when no Clang headers are present.
   */
  private static void ensureLinuxBindgenHeaders(Map<String, String> env)
      throws IOException, InterruptedException {
    String existing = env.get("BINDGEN_EXTRA_CLANG_ARGS");
    if (existing != null && !existing.isBlank()) {
      return;
    }
    for (Path base : List.of(Path.of("/usr/lib/clang"), Path.of("/usr/lib"))) {
      if (!Files.isDirectory(base)) {
        continue;
      }
      try (Stream<Path> dirs = Files.list(base)) {
        for (Path dir : dirs.toList()) {
          String name = dir.getFileName().toString();
          if (base.getFileName().toString().equals("clang")
              && Files.isRegularFile(dir.resolve("include").resolve("stddef.h"))) {
            return;
          }
          if (name.startsWith("llvm-")) {
            Path clangDir = dir.resolve("lib").resolve("clang");
            if (Files.isDirectory(clangDir)) {
              try (Stream<Path> versions = Files.list(clangDir)) {
                if (versions.anyMatch(
                    v -> Files.isRegularFile(v.resolve("include").resolve("stddef.h")))) {
                  return;
                }
              }
            }
          }
        }
      }
    }
    String cc = env.get("CC") == null || env.get("CC").isBlank()
        ? "cc"
        : env.get("CC").trim().split("\\s+")[0];
    try {
      Process process = new ProcessBuilder(cc, "-print-file-name=include")
          .redirectErrorStream(true)
          .start();
      String out =
          new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
      if (process.waitFor() == 0 && !out.isEmpty()) {
        Path include = Path.of(out);
        if (Files.isRegularFile(include.resolve("stddef.h"))) {
          env.put("BINDGEN_EXTRA_CLANG_ARGS", "-isystem " + include);
        }
      }
    } catch (IOException e) {
      // let bindgen report the missing headers
    }
  }

  private static void unpack(
      String label, Library library, Path archive, Path target, Path log, WindowsTools windows)
      throws IOException, InterruptedException, Failure {
    String name = archive.getFileName().toString();
    if (name.endsWith(".tar.xz") && windows != null) {
      windows.untar(label, library, archive, target, log);
    } else if (name.endsWith(".tar.xz")) {
      // The JDK cannot read xz. GNU tar strips a leading / and refuses names that contain "..".
      run(
          label,
          library,
          List.of("tar", "-xJf", archive.toString(), "-C", target.toString()),
          log,
          null);
    } else {
      unzip(archive, target);
    }
  }

  private static Path singleRoot(Path source, String markerFile) throws IOException {
    try (Stream<Path> children = Files.list(source)) {
      List<Path> list = children.toList();
      if ((markerFile == null || !Files.exists(source.resolve(markerFile)))
          && list.size() == 1
          && Files.isDirectory(list.getFirst())) {
        return list.getFirst();
      }
    }
    return source;
  }

  private static void buildFromSource(
      String label,
      Path config,
      String platform,
      Library library,
      Path archive,
      Path builds,
      Path prefix,
      boolean install)
      throws IOException, InterruptedException, Failure {
    Path work = builds.resolve(library.name());
    // Null when building for Linux.
    WindowsTools windows = null;
    if (platform.startsWith("windows-")) {
      windows = WindowsTools.find(label, library);
    } else {
      String cc = System.getenv("CC") == null || System.getenv("CC").isBlank()
          ? "cc"
          : System.getenv("CC").trim().split("\\s+")[0];
      require(label, library, "cmake", "CMake 3.16 or later", "cmake");
      require(label, library, "make", "make", "make");
      require(label, library, cc, "a C compiler", "build-essential");
      require(label, library, "pkg-config", "pkg-config", "pkg-config");
    }

    deleteTree(work);
    Path source = Files.createDirectories(work.resolve("source"));
    Path tree = work.resolve("build");
    Path log = work.resolve("build.log");
    long start = System.nanoTime();
    System.out.println(label + ": building " + library.name() + " " + library.version() + " from "
        + library.archiveName() + ", log in " + log);
    if (library.archiveName().endsWith(".tar.xz") && windows != null) {
      windows.untar(label, library, archive, source, log);
    } else if (library.archiveName().endsWith(".tar.xz")) {
      // The JDK cannot read xz. GNU tar strips a leading / and refuses names that contain "..".
      run(
          label,
          library,
          List.of("tar", "-xJf", archive.toString(), "-C", source.toString()),
          log,
          null);
    } else {
      unzip(archive, source);
    }
    // A source archive usually holds one folder with everything in it.
    Path root = source;
    try (Stream<Path> children = Files.list(source)) {
      List<Path> list = children.toList();
      if (!Files.exists(source.resolve("CMakeLists.txt")) && list.size() == 1) {
        root = list.getFirst();
      }
    }
    List<String> configure = new ArrayList<>(
        windows != null
            ? List.of(
                windows.cmake().toString(),
                "-S",
                root.toString(),
                "-B",
                tree.toString(),
                "-G",
                windows.generator())
            : List.of(
                "cmake", "-S", root.toString(), "-B", tree.toString(), "-G", "Unix Makefiles"));
    if (prefix != null) {
      configure.add("-DCMAKE_PREFIX_PATH=" + prefix);
      if (install) {
        configure.add("-DCMAKE_INSTALL_PREFIX=" + prefix);
      }
    }
    configure.addAll(library.cmake());
    run(label, library, configure, log, windows);
    List<String> off = new ArrayList<>();
    for (String line : read(log)) {
      Matcher result = CMAKE_RESULT.matcher(line.strip());
      if (result.matches()
          && !result.group(2).equals("ON")
          && library.cmake().contains("-D" + result.group(1) + "=ON")) {
        off.add(result.group(1));
      }
    }
    if (!off.isEmpty() && windows != null) {
      throw new Failure(label + ": cmake turned off " + String.join(", ", off) + ", which "
          + library.name() + ".cmake sets ON. The log says why: " + log + "\n"
          + "Fix that and build again, or build without the native libraries:"
          + " mvn verify -P '!" + label + "'");
    } else if (!off.isEmpty()) {
      throw new Failure(label + ": cmake turned off " + String.join(", ", off) + ", which "
          + library.name() + ".cmake sets ON, because development files are missing.\n"
          + "The log says which: " + log + "\n"
          + config + " names the packages to install on Debian and Ubuntu.\n"
          + "Install them and build again, or build without the native libraries:"
          + " mvn verify -P '!" + label + "'");
    }
    run(
        label,
        library,
        windows != null
            ? List.of(windows.cmake().toString(), "--build", tree.toString())
            : List.of(
                "make", "-C", tree.toString(), "-j" + Runtime.getRuntime().availableProcessors()),
        log,
        windows);
    if (install) {
      run(
          label,
          library,
          List.of(
              windows != null ? windows.cmake().toString() : "cmake", "--install", tree.toString()),
          log,
          windows);
      // zlib 1.4 installs its static MSVC archive as libzs.lib; CMake's FindZLIB looks for zs only
      // from 4.2 on, so copy it to zlibstatic.lib for older CMake versions such as VS 2022's.
      Path libzs = prefix.resolve("lib").resolve("libzs.lib");
      Path zlibstatic = prefix.resolve("lib").resolve("zlibstatic.lib");
      if (Files.isRegularFile(libzs) && !Files.exists(zlibstatic)) {
        Files.copy(libzs, zlibstatic);
      }
    } else {
      Path entry = tree.resolve(library.entry());
      if (!Files.isRegularFile(entry)) {
        throw new Failure(config + ": the build of " + library.name() + " made no file "
            + library.entry() + ". Correct " + library.name() + ".entry.");
      }
      Files.copy(
          entry, work.resolve(library.file())); // follows a symbolic link such as libSDL3.so.0
    }
    deleteTree(source);
    deleteTree(tree);
    System.out.printf(
        Locale.ROOT,
        "%s: built %s in %d s%n",
        label,
        library.name(),
        (System.nanoTime() - start) / 1_000_000_000L);
  }

  /** Fails with what to install if {@code tool --version} cannot be run. */
  private static void require(
      String label, Library library, String tool, String what, String debian)
      throws InterruptedException, Failure {
    try {
      Process process = new ProcessBuilder(tool, "--version")
          .redirectErrorStream(true)
          .redirectOutput(ProcessBuilder.Redirect.DISCARD)
          .start();
      if (process.waitFor() == 0) {
        return;
      }
    } catch (IOException e) {
      // not installed, or not on the PATH
    }
    throw new Failure(label + ": building " + library.name() + " needs " + what + ", but '"
        + tool + " --version' does not run.\n"
        + "Install it (on Debian and Ubuntu: sudo apt install " + debian + ") and build again,\n"
        + "or build without the native libraries: mvn verify -P '!" + label + "'");
  }

  /**
   * Runs {@code command}, appending its output to {@code log}: for Windows ({@code windows} not
   * null) in the environment of Visual Studio's developer prompt, else in this process's.
   */
  private static void run(
      String label, Library library, List<String> command, Path log, WindowsTools windows)
      throws IOException, InterruptedException, Failure {
    run(
        label,
        library,
        command,
        log,
        windows == null ? null : windows.environment(),
        windows != null);
  }

  private static void run(
      String label,
      Library library,
      List<String> command,
      Path log,
      Map<String, String> environment,
      boolean isWindows)
      throws IOException, InterruptedException, Failure {
    Files.writeString(
        log,
        "$ " + String.join(" ", command) + "\n",
        StandardOpenOption.CREATE,
        StandardOpenOption.APPEND);
    ProcessBuilder builder = new ProcessBuilder(command)
        .redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()));
    if (environment != null) {
      builder.environment().clear();
      builder.environment().putAll(environment);
    }
    int status = builder.start().waitFor();
    if (status != 0) {
      List<String> lines = read(log);
      throw new Failure(label + ": building " + library.name() + " failed: " + command.getFirst()
          + " ended with status " + status + ". The end of " + log + ":\n\n  "
          + String.join("\n  ", lines.subList(Math.max(0, lines.size() - 20), lines.size()))
          + (isWindows
              ? "\n\nWhen cmake fails, the usual cause is a Visual Studio installation without a"
                  + " Windows SDK, which its\ninstaller adds, or a CMake older than 3.16. Fix that"
                  + " and build again, or build without the native libraries:"
              : "\n\nA missing development package is the usual cause; natives.properties names"
                  + " the packages.\nInstall them and build again, or build without the native"
                  + " libraries:")
          + " mvn verify -P '!" + label + "'");
    }
  }

  private static List<String> read(Path log) throws IOException {
    // Compilers write in the user's locale; a malformed byte must not hide the message.
    return new String(Files.readAllBytes(log), StandardCharsets.UTF_8).lines().toList();
  }

  /**
   * The tools that build a library from source for Windows. None of them has to be on the user's
   * PATH:
   *
   * <ul>
   *   <li>Visual Studio 2022 or later, or its Build Tools, with the C++ x64 tools: the
   *       installation of the developer prompt the tool runs in ({@code VSINSTALLDIR}), else the
   *       newest one that {@code vswhere.exe} finds, one with Visual Studio's own CMake first.
   *       Every command runs in the environment that its {@code VsDevCmd.bat} sets up, which has
   *       cl, link and nmake on the PATH.
   *   <li>cmake: the file that the environment variable {@code CMAKE} names, else the first
   *       {@code cmake.exe} on that environment's PATH, where VsDevCmd puts Visual Studio's own
   *       (the component "C++ CMake tools for Windows") ahead of the user's PATH.
   *   <li>The generator: Ninja when that PATH has {@code ninja.exe}, which the same component
   *       brings, else NMake, which compiles one file at a time and takes more than twice as
   *       long.
   *   <li>Windows' own {@code tar.exe} for a {@code .tar.xz} archive.
   * </ul>
   *
   * @param environment the environment of the developer prompt, with names in any case
   */
  record WindowsTools(Path cmake, String generator, Map<String, String> environment) {

    private static final Path VSDEVCMD = Path.of("Common7", "Tools", "VsDevCmd.bat");
    private static final String VC_TOOLS = "Microsoft.VisualStudio.Component.VC.Tools.x86.x64";
    private static final String VC_CMAKE = "Microsoft.VisualStudio.Component.VC.CMake.Project";
    // When set, cmd runs no program from the current folder by its bare name, as VsDevCmd does.
    private static final String NO_CURRENT_FOLDER = "NoDefaultCurrentDirectoryInExePath";
    private static final String SCRIPT_VARIABLE = "RETHINKJ_UI_VSDEVCMD";

    private static WindowsTools found;

    /** Finds the tools once per run, or fails with what is missing and how to provide it. */
    static WindowsTools find(String label, Library library)
        throws IOException, InterruptedException, Failure {
      if (found != null) {
        return found;
      }
      if (!System.getProperty("os.name", "").startsWith("Windows")) {
        throw new Failure(label + ": " + library.name() + " is built from source with Visual"
            + " Studio, which needs Windows.\nBuild " + label + " on Windows, or build without"
            + " the native libraries: mvn verify -P '!" + label + "'");
      }
      Path vs = visualStudio(label, library);
      Map<String, String> environment = developerEnvironment(label, vs);
      if (onPath(environment, "cl.exe") == null) {
        throw new Failure(label + ": building " + library.name() + " needs the C++ x64 tools of"
            + " Visual Studio, but " + vs + "\nhas none: its VsDevCmd.bat puts no cl.exe on the"
            + " PATH. Add the workload \"Desktop development with C++\"\nto it with the Visual"
            + " Studio Installer, or set VSINSTALLDIR to an installation that has it, and build"
            + " again,\nor build without the native libraries: mvn verify -P '!" + label + "'");
      }
      Path cmake = cmake(label, library, vs, environment);
      String version = cmakeVersion(label, library, cmake, environment);
      String generator = onPath(environment, "ninja.exe") != null ? "Ninja" : "NMake Makefiles";
      System.out.println(label + ": building with Visual Studio "
          + environment.get("VisualStudioVersion") + " (MSVC " + environment.get("VCToolsVersion")
          + ") in " + vs + ", " + version + " in " + cmake + ", generator " + generator);
      found = new WindowsTools(cmake, generator, environment);
      return found;
    }

    /** The folder of the Visual Studio installation to build with. */
    private static Path visualStudio(String label, Library library)
        throws IOException, InterruptedException, Failure {
      String chosen = System.getenv("VSINSTALLDIR");
      if (chosen != null && !chosen.isBlank()) {
        Path vs = path(chosen);
        if (vs == null || !Files.isRegularFile(vs.resolve(VSDEVCMD))) {
          throw new Failure(label + ": VSINSTALLDIR is " + chosen.strip() + ", which has no "
              + VSDEVCMD + ".\nSet it to the folder of a Visual Studio installation, or remove it"
              + " to build with the newest one\nthat has the C++ x64 tools, and build again.");
        }
        return vs;
      }
      String programs = System.getenv("ProgramFiles(x86)");
      Path vswhere = Path.of(
          programs == null || programs.isBlank() ? "C:\\Program Files (x86)" : programs.strip(),
          "Microsoft Visual Studio",
          "Installer",
          "vswhere.exe");
      if (Files.isRegularFile(vswhere)) {
        for (List<String> components : List.of(List.of(VC_TOOLS, VC_CMAKE), List.of(VC_TOOLS))) {
          List<String> command = new ArrayList<>(List.of(
              vswhere.toString(),
              "-latest",
              "-products",
              "*",
              "-utf8",
              "-property",
              "installationPath",
              "-requires"));
          command.addAll(components);
          Process process = new ProcessBuilder(command)
              .redirectError(ProcessBuilder.Redirect.DISCARD)
              .start();
          String out =
              new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
          Path vs = process.waitFor() == 0 && !out.isEmpty() ? path(out) : null;
          if (vs != null && Files.isRegularFile(vs.resolve(VSDEVCMD))) {
            return vs;
          }
        }
      }
      throw new Failure(label + ": building " + library.name() + " needs Visual Studio 2022 or"
          + " later, or its Build Tools,\nwith the C++ x64 tools, but "
          + (Files.isRegularFile(vswhere)
              ? "vswhere.exe finds no such installation."
              : "there is no " + vswhere + ",\nwhich the Visual Studio Installer puts there.")
          + "\nInstall the workload \"Desktop development with C++\" with the Visual Studio"
          + " Installer\n(https://visualstudio.microsoft.com/downloads/; the Build Tools are"
          + " enough) and build again,\nor set VSINSTALLDIR to the folder of an installation that"
          + " has it,\nor build without the native libraries: mvn verify -P '!" + label + "'");
    }

    /**
     * The environment that the {@code VsDevCmd.bat} of the installation sets up for x64. The
     * script that runs it is plain ASCII and names no path, so that cmd reads it the same in
     * every code page; the environment comes back in UTF-16 on standard output and is written to
     * no file. VsDevCmd runs {@code vswhere.exe} from its own folder, so the variable that forbids
     * that is unset while it runs, and set again for the build.
     */
    private static Map<String, String> developerEnvironment(String label, Path vs)
        throws IOException, InterruptedException, Failure {
      Path cmd = system32("cmd.exe");
      Path dir = Files.createTempDirectory("rethinkj-ui-vsdevcmd-");
      try {
        Path log = dir.resolve("vsdevcmd.log");
        Files.writeString(
            dir.resolve("environment.cmd"),
            "@echo off\r\n"
                + "set \"" + NO_CURRENT_FOLDER + "=\"\r\n"
                + "call \"%" + SCRIPT_VARIABLE + "%\" -arch=amd64 -host_arch=amd64 -no_logo"
                + " > vsdevcmd.log 2>&1\r\n"
                + "if errorlevel 1 exit /b 1\r\n"
                + "set \"" + SCRIPT_VARIABLE + "=\"\r\n"
                + "\"%ComSpec%\" /d /u /c set\r\n",
            StandardCharsets.US_ASCII);
        ProcessBuilder builder = new ProcessBuilder(
                cmd.toString(), "/d", "/c", ".\\environment.cmd")
            .directory(dir.toFile())
            .redirectError(
                ProcessBuilder.Redirect.appendTo(dir.resolve("cmd.log").toFile()));
        builder.environment().put(SCRIPT_VARIABLE, vs.resolve(VSDEVCMD).toString());
        builder.environment().put("ComSpec", cmd.toString());
        Process process = builder.start();
        String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_16LE);
        int status = process.waitFor();
        Map<String, String> environment = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String line : out.split("\r\n")) {
          int equals = line.indexOf('=', 1);
          if (equals > 0) {
            environment.put(line.substring(0, equals), line.substring(equals + 1));
          }
        }
        if (status != 0 || !environment.containsKey("PATH")) {
          List<String> lines = new ArrayList<>();
          for (Path file : List.of(log, dir.resolve("cmd.log"))) {
            if (Files.isRegularFile(file)) {
              lines.addAll(read(file));
            }
          }
          throw new Failure(label + ": " + vs.resolve(VSDEVCMD) + " -arch=amd64 failed with"
              + " status " + status + ":\n\n  "
              + String.join("\n  ", lines.subList(Math.max(0, lines.size() - 20), lines.size()))
              + "\n\nRepair the installation with the Visual Studio Installer, or set VSINSTALLDIR"
              + " to another one, and build again,\nor build without the native libraries:"
              + " mvn verify -P '!" + label + "'");
        }
        environment.remove(NO_CURRENT_FOLDER);
        String noCurrentFolder = System.getenv(NO_CURRENT_FOLDER);
        if (noCurrentFolder != null) {
          environment.put(NO_CURRENT_FOLDER, noCurrentFolder);
        }
        return environment;
      } finally {
        deleteTree(dir);
      }
    }

    /** The cmake to build with. */
    private static Path cmake(
        String label, Library library, Path vs, Map<String, String> environment) throws Failure {
      String named = System.getenv("CMAKE");
      if (named != null && !named.isBlank()) {
        Path cmake = path(named);
        if (cmake == null || !Files.isRegularFile(cmake)) {
          throw new Failure(label + ": CMAKE is " + named.strip() + ", which is not a file.\n"
              + "Set it to the path of cmake.exe, or remove it to use the cmake.exe on the PATH"
              + " or Visual Studio's,\nand build again.");
        }
        return cmake;
      }
      Path cmake = onPath(environment, "cmake.exe");
      if (cmake != null) {
        return cmake;
      }
      throw new Failure(label + ": building " + library.name() + " needs CMake 3.16 or later,"
          + " but CMAKE is not set, and neither the PATH\nnor Visual Studio in " + vs
          + " has cmake.exe. Either\n"
          + "- add the component \"C++ CMake tools for Windows\" to that installation with the"
          + " Visual Studio Installer\n  and build again,\n"
          + "- or, without installing anything, unpack the Windows x64 ZIP from"
          + " https://cmake.org/download/ anywhere\n  and build once with CMAKE set to its"
          + " cmake.exe; later builds reuse what it builds in fetched\\builds:\n"
          + "    $env:CMAKE = '<folder>\\bin\\cmake.exe'; mvn verify\n"
          + "- or build without the native libraries: mvn verify -P '!" + label + "'");
    }

    /** The first line of {@code cmake --version}, such as "cmake version 4.3.1". */
    private static String cmakeVersion(
        String label, Library library, Path cmake, Map<String, String> environment)
        throws InterruptedException, Failure {
      try {
        ProcessBuilder builder =
            new ProcessBuilder(cmake.toString(), "--version").redirectErrorStream(true);
        builder.environment().clear();
        builder.environment().putAll(environment);
        Process process = builder.start();
        List<String> lines = new String(
                process.getInputStream().readAllBytes(), StandardCharsets.UTF_8)
            .lines()
            .toList();
        if (process.waitFor() == 0 && !lines.isEmpty()) {
          return lines.getFirst().strip();
        }
      } catch (IOException e) {
        // reported below
      }
      throw new Failure(label + ": building " + library.name() + " needs CMake 3.16 or later,"
          + " but '" + cmake + " --version' does not run.\nRepair or replace that CMake, or set"
          + " CMAKE to another cmake.exe, and build again,\nor build without the native"
          + " libraries: mvn verify -P '!" + label + "'");
    }

    /**
     * Unpacks a {@code .tar.xz} archive with Windows' own {@code tar.exe}, which reads xz. That
     * tar cannot make a symbolic link without a privilege that few users have, and fails, so it
     * does not unpack the archive but rewrites it as a zip archive, which the JDK unpacks. A link
     * becomes a file that holds the path it points to, as Git makes links where it cannot make
     * them; HarfBuzz's archive has one, CLAUDE.md.
     */
    void untar(String label, Library library, Path archive, Path source, Path log)
        throws IOException, InterruptedException, Failure {
      Path tar = system32("tar.exe");
      if (!Files.isRegularFile(tar)) {
        throw new Failure(label + ": unpacking " + archive.getFileName() + " needs " + tar
            + ", which Windows has had since Windows 10 version 1803.");
      }
      Path zip = source.resolveSibling("source.zip");
      run(
          label,
          library,
          List.of(
              tar.toString(),
              "-c",
              "-f",
              zip.toString(),
              "--format",
              "zip",
              "--options",
              "zip:compression=store",
              "@" + archive),
          log,
          this);
      unzip(zip, source);
      Files.delete(zip);
    }

    /** Finds {@code cargo.exe} on PATH or in {@code %USERPROFILE%\.cargo\bin}, updating PATH. */
    static Path cargo(String label, Library library, Map<String, String> environment)
        throws Failure {
      Path cargo = onPath(environment, "cargo.exe");
      if (cargo != null) {
        return cargo;
      }
      String home = environment.get("USERPROFILE");
      if (home != null && !home.isBlank()) {
        Path bin = Path.of(home.strip(), ".cargo", "bin");
        Path candidate = bin.resolve("cargo.exe");
        if (Files.isRegularFile(candidate)) {
          String existing = environment.get("PATH");
          environment.put("PATH", existing == null ? bin.toString() : bin + ";" + existing);
          return candidate;
        }
      }
      throw new Failure(label + ": building " + library.name() + " needs Rust and Cargo 1.87 or"
          + " later, but cargo.exe is not on the PATH or in %USERPROFILE%\\.cargo\\bin.\n"
          + "Install Rust from https://rustup.rs/ and build again,\n"
          + "or build without the native libraries: mvn verify -P '!" + label + "'");
    }

    /** Sets {@code LIBCLANG_PATH} when unset and {@code libclang.dll} is in a standard folder. */
    static void ensureLibclang(Map<String, String> environment) {
      String existing = environment.get("LIBCLANG_PATH");
      if (existing != null && !existing.isBlank()) {
        return;
      }
      List<Path> candidates = new ArrayList<>();
      String programFiles = environment.get("ProgramFiles");
      candidates.add(Path.of(
          programFiles == null || programFiles.isBlank()
              ? "C:\\Program Files"
              : programFiles.strip(),
          "LLVM",
          "bin"));
      String vs = environment.get("VSINSTALLDIR");
      if (vs != null && !vs.isBlank()) {
        candidates.add(Path.of(vs.strip(), "VC", "Tools", "Llvm", "x64", "bin"));
      }
      for (Path dir : candidates) {
        if (Files.isRegularFile(dir.resolve("libclang.dll"))) {
          environment.put("LIBCLANG_PATH", dir.toString());
          return;
        }
      }
    }

    private static Path system32(String file) {
      String root = System.getenv("SystemRoot");
      return Path.of(
          root == null || root.isBlank() ? "C:\\Windows" : root.strip(), "System32", file);
    }

    /** The file in the first folder of the environment's PATH that has it, or null. */
    private static Path onPath(Map<String, String> environment, String file) {
      String path = environment.get("PATH");
      for (String folder : path == null ? new String[0] : path.split(";")) {
        Path candidate = path(folder.strip().replace("\"", ""));
        if (candidate != null && Files.isRegularFile(candidate.resolve(file))) {
          return candidate.resolve(file);
        }
      }
      return null;
    }

    /** The absolute path that {@code text} names, or null. */
    private static Path path(String text) {
      try {
        Path path = Path.of(text.strip());
        return text.isBlank() || !path.isAbsolute() ? null : path;
      } catch (java.nio.file.InvalidPathException e) {
        return null;
      }
    }
  }

  /**
   * The entry {@code name} of the zip archive, or null. An archive made on Windows may separate
   * folders with backslashes, as the DirectX Shader Compiler's does, though the zip format asks
   * for /; {@code name} is always written with /.
   */
  private static ZipEntry entry(ZipFile zip, String name) {
    ZipEntry entry = zip.getEntry(name);
    if (entry != null) {
      return entry;
    }
    return zip.stream()
        .filter(e -> e.getName().replace('\\', '/').equals(name))
        .findFirst()
        .orElse(null);
  }

  /** Unpacks the zip archive into {@code target}, refusing entries that point outside it. */
  private static void unzip(Path archive, Path target) throws IOException, Failure {
    try (ZipFile zip = new ZipFile(archive.toFile())) {
      for (ZipEntry entry : Collections.list(zip.entries())) {
        Path path = target.resolve(entry.getName()).normalize();
        if (!path.startsWith(target) || path.equals(target)) {
          throw new Failure(archive + " has an entry outside its folder: " + entry.getName());
        }
        if (entry.isDirectory()) {
          Files.createDirectories(path);
        } else {
          Files.createDirectories(path.getParent());
          try (InputStream in = zip.getInputStream(entry)) {
            Files.copy(in, path);
          }
        }
      }
    }
  }

  /** The SONAME of a 64-bit ELF library, or null for a file without one, such as a DLL. */
  static String soname(Path file) throws IOException {
    byte[] bytes = Files.readAllBytes(file);
    ByteBuffer elf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    if (bytes.length < 64 || elf.getInt(0) != 0x464c457f || elf.get(4) != 2 || elf.get(5) != 1) {
      return null;
    }
    long sections = elf.getLong(0x28);
    int size = Short.toUnsignedInt(elf.getShort(0x3a));
    int count = Short.toUnsignedInt(elf.getShort(0x3c));
    for (int i = 0; i < count; i++) {
      int header = Math.toIntExact(sections + (long) i * size);
      if (elf.getInt(header + 4) != 6) { // SHT_DYNAMIC
        continue;
      }
      int linked = Math.toIntExact(sections + (long) elf.getInt(header + 0x28) * size);
      int strings = Math.toIntExact(elf.getLong(linked + 0x18));
      int end = Math.toIntExact(elf.getLong(header + 0x18) + elf.getLong(header + 0x20));
      for (int at = Math.toIntExact(elf.getLong(header + 0x18)); at + 16 <= end; at += 16) {
        long tag = elf.getLong(at);
        if (tag == 0) { // DT_NULL
          break;
        }
        if (tag == 14) { // DT_SONAME
          int from = strings + Math.toIntExact(elf.getLong(at + 8));
          int to = from;
          while (bytes[to] != 0) {
            to++;
          }
          return new String(bytes, from, to - from, StandardCharsets.UTF_8);
        }
      }
    }
    return null;
  }

  private static Failure cannotDownload(String label, URI archiveUri, Path archive, String reason) {
    return new Failure(label + ": cannot download " + archiveUri + "\n"
        + "  (" + reason + ")\n"
        + "\n"
        + "The build needs each archive once and works offline afterwards. Either\n"
        + "- fix the network access and build again. Behind a proxy, set HTTPS_PROXY, or run\n"
        + "    java -Dhttps.proxyHost=<host> -Dhttps.proxyPort=<port> scripts/FetchNatives.java "
        + label + "\n"
        + "- or download the archive yourself, save it as\n"
        + "    " + archive + "\n"
        + "  and build again,\n"
        + "- or build without the native libraries: mvn verify -P '!" + label + "'");
  }

  /** The exception and its causes, as the HTTP client's exceptions often have no message. */
  private static String describe(Throwable failure) {
    List<String> parts = new ArrayList<>();
    for (Throwable t = failure; t != null; t = t.getCause()) {
      String part = t.getMessage() == null || t.getMessage().isBlank()
          ? t.getClass().getName()
          : t.getClass().getName() + ": " + t.getMessage();
      if (parts.isEmpty() || !parts.getLast().equals(part)) {
        parts.add(part);
      }
    }
    return String.join(", caused by ", parts);
  }

  private static HttpClient client() {
    if (client == null) {
      client = HttpClient.newBuilder()
          .followRedirects(HttpClient.Redirect.NORMAL)
          .connectTimeout(Duration.ofSeconds(30))
          .proxy(proxy())
          .build();
    }
    return client;
  }

  /** The proxy from -Dhttps.proxyHost, else from HTTPS_PROXY, else the operating system's. */
  private static ProxySelector proxy() {
    if (System.getProperty("https.proxyHost") == null) {
      String variable = System.getenv("HTTPS_PROXY");
      if (variable == null || variable.isBlank()) {
        variable = System.getenv("https_proxy");
      }
      if (variable != null && !variable.isBlank()) {
        variable = variable.trim();
        URI uri = URI.create(variable.contains("://") ? variable : "http://" + variable);
        if (uri.getHost() != null) {
          int port = uri.getPort() != -1 ? uri.getPort() : 80;
          return ProxySelector.of(new InetSocketAddress(uri.getHost(), port));
        }
      }
    }
    return ProxySelector.getDefault();
  }

  private static String value(Properties properties, Path config, String key, Pattern pattern)
      throws Failure {
    String value = properties.getProperty(key);
    if (value == null || value.isBlank()) {
      throw new Failure(config + " has no value for " + key + ".");
    }
    value = value.trim();
    if (pattern != null && !pattern.matcher(value).matches()) {
      throw new Failure(config + ": '" + value + "' is not a valid value for " + key + ".");
    }
    return value;
  }

  /** {@code source}: the archive holds source to build, which may also come as {@code .tar.xz}. */
  private static URI uri(Path config, String key, String value, boolean source) throws Failure {
    try {
      URI uri = new URI(value);
      String path = uri.getPath();
      if ("https".equals(uri.getScheme())
          && path != null
          && (path.endsWith(".zip") || source && path.endsWith(".tar.xz"))) {
        return uri;
      }
    } catch (java.net.URISyntaxException e) {
      // reported below
    }
    throw new Failure(config + ": " + key + " must be the https URL of a .zip file"
        + (source ? " or a .tar.xz file." : "."));
  }

  private static String sha256(Path file) throws IOException {
    MessageDigest digest = digest();
    try (InputStream in = Files.newInputStream(file)) {
      byte[] buffer = new byte[1 << 16];
      for (int n; (n = in.read(buffer)) > 0; ) {
        digest.update(buffer, 0, n);
      }
    }
    return hex(digest.digest());
  }

  private static MessageDigest digest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new AssertionError("every JDK has SHA-256", e);
    }
  }

  private static String hex(byte[] bytes) {
    return HexFormat.of().formatHex(bytes);
  }

  private static void deleteTree(Path root) throws IOException {
    if (!Files.exists(root)) {
      return;
    }
    try (Stream<Path> paths = Files.walk(root)) {
      for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(path);
      }
    }
  }
}
