import net.jpountz.lz4.LZ4Factory;
import net.jpountz.lz4.LZ4FrameInputStream;
import net.jpountz.lz4.LZ4FrameOutputStream;
import net.jpountz.xxhash.XXHashFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

// Java 21: java -cp lz4-java-1.8.0.jar PackNatives.java original.jar natives/ patched.jar
public final class PackNatives {
    private static final String SHA256 = "15fb660a0d368204b37f3967bfcc48137397b7174ca2945c5635cc4539c755f8";
    private static final String BUNDLE = "natives/sable_rapier/sable_rapier_binaries.zip.l4z";
    private static final Set<String> TARGETS = Set.of(
        "sable_rapier_x86_64_macos.dylib", "sable_rapier_aarch64_macos.dylib",
        "sable_rapier_x86_64_linux.so", "sable_rapier_aarch64_linux.so",
        "sable_rapier_x86_64_windows.dll", "sable_rapier_aarch64_windows.dll");
    private static final String NOTICE = """
        CSC: Aviation · Sable 1.2.2
        本地修改了六个平台的原生库，在主惯量坐标系中计算陀螺效应。
        Java 类、版本号和网络协议保持不变。
        All six native libraries were modified locally to compute gyroscopic effects
        in the principal inertia frame. Java classes, version and network protocol are unchanged.
        Rapier 上游 / Rapier upstream
        https://github.com/ryanhcode/rapier/commit/38e92f117590862481a53df6fc69a5d893e29186
        """;

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected original.jar natives/ patched.jar");
        Path source = Path.of(args[0]), dir = Path.of(args[1]), output = Path.of(args[2]).toAbsolutePath();
        if (Files.exists(output) && Files.isSameFile(source, output))
            throw new IOException("Keep the original JAR separate");
        byte[] jar = Files.readAllBytes(source);
        if (!SHA256.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar))))
            throw new IOException("Unexpected Sable 1.2.2 JAR SHA-256");
        try (var files = Files.list(dir)) {
            var names = files.map(p -> p.getFileName().toString()).collect(Collectors.toSet());
            if (!names.equals(TARGETS)) throw new IOException("Expected exactly " + TARGETS + ", found " + names);
        }

        Path temp = Files.createTempFile(output.getParent(), ".sable-", ".tmp");
        try {
            try (var in = new ZipInputStream(new ByteArrayInputStream(jar));
                 var out = new ZipOutputStream(Files.newOutputStream(temp))) {
                boolean replaced = false;
                for (ZipEntry item; (item = in.getNextEntry()) != null; ) {
                    out.putNextEntry(entry(item.getName()));
                    if (BUNDLE.equals(item.getName())) {
                        pack(in.readAllBytes(), dir).writeTo(out);
                        replaced = true;
                    } else in.transferTo(out);
                    out.closeEntry();
                }
                if (!replaced) throw new IOException("Missing " + BUNDLE);
                out.putNextEntry(entry("META-INF/csc-aviation-gyro.txt"));
                out.write(NOTICE.getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
            Files.move(temp, output, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // 仅用原包核对名称、顺序和内容差异。 / Use the original only to verify names, order and changes.
    private static ByteArrayOutputStream pack(byte[] original, Path dir) throws IOException {
        var remaining = new HashSet<>(TARGETS);
        var packed = new ByteArrayOutputStream();
        try (var old = new ZipInputStream(new LZ4FrameInputStream(new ByteArrayInputStream(original)));
             var zip = new ZipOutputStream(new LZ4FrameOutputStream(packed, LZ4FrameOutputStream.BLOCKSIZE.SIZE_4MB,
                 -1, LZ4Factory.safeInstance().fastCompressor(), XXHashFactory.safeInstance().hash32(),
                 LZ4FrameOutputStream.FLG.Bits.BLOCK_INDEPENDENCE))) {
            for (ZipEntry item; (item = old.getNextEntry()) != null; ) {
                String name = item.getName();
                if (!remaining.remove(name)) throw new IOException("Unexpected or duplicate native " + name);
                Path file = dir.resolve(name);
                if (!Files.isRegularFile(file)) throw new IOException("Missing native " + file);
                byte[] bytes = Files.readAllBytes(file);
                if (bytes.length == 0 || Arrays.equals(bytes, old.readAllBytes()))
                    throw new IOException("Empty or unchanged native " + name);
                // 与 Sable 一致，内层 ZIP 不压缩，外层统一使用 LZ4。 / Match Sable's LZ4 frame over a stored ZIP.
                var entry = entry(name);
                var crc = new CRC32();
                crc.update(bytes);
                entry.setMethod(ZipEntry.STORED);
                entry.setSize(bytes.length);
                entry.setCrc(crc.getValue());
                zip.putNextEntry(entry);
                zip.write(bytes);
                zip.closeEntry();
            }
        }
        if (!remaining.isEmpty()) throw new IOException("Missing original natives " + remaining);
        return packed;
    }

    private static ZipEntry entry(String name) {
        var entry = new ZipEntry(name);
        entry.setTimeLocal(LocalDateTime.of(1980, 2, 1, 0, 0));
        return entry;
    }
}
