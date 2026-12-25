package day.pithos.log4mc.output;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** 1回分の記録。圧縮と削除は、書き終わったものだけに行う。log4mc が作ったファイルだけを扱い、人が置いたファイルには触らない。 */
final class PastRun {
    private static final String COMPRESSED_SUFFIX = ".gz";
    private static final String TEMPORARY_SUFFIX = ".tmp";
    private static final int BUFFER_SIZE = 64 * 1024;

    private final Path dir;

    PastRun(Path dir) {
        this.dir = dir;
    }

    String name() {
        return dir.getFileName().toString();
    }

    /** あるファイルだけを、消してよい順に返す。状態を示す recorder.json は最後にする。 */
    private List<Path> files() {
        List<Path> files = new ArrayList<>();
        for (RecordFile file : RecordFile.values()) {
            Path plain = dir.resolve(file.fileName());
            files.add(compressed(plain));
            files.add(temporary(compressed(plain)));
            files.add(plain);
        }
        Path status = dir.resolve(RecorderStatus.FILE_NAME);
        files.add(temporary(status));
        files.add(status);
        files.removeIf(file -> !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS));
        return files;
    }

    private static Path compressed(Path file) {
        return file.resolveSibling(file.getFileName() + COMPRESSED_SUFFIX);
    }

    private static Path temporary(Path file) {
        return file.resolveSibling(file.getFileName() + TEMPORARY_SUFFIX);
    }

    boolean isEmpty() {
        return files().isEmpty();
    }

    long size() throws IOException {
        long size = 0;
        for (Path file : files()) {
            try {
                size += Files.size(file);
            } catch (NoSuchFileException e) {
                // 今の記録を量るときは、recorder.json の置き換えと重なって一時ファイルが消えることがある
            }
        }
        return size;
    }

    /** 最後に書いた時刻。起動が長く続くことがあるので、始まりの時刻では古さを決められない。 */
    Instant lastWrittenAt() throws IOException {
        Instant last = Instant.EPOCH;
        for (Path file : files()) {
            Instant modified = Files.getLastModifiedTime(file).toInstant();
            if (modified.isAfter(last)) {
                last = modified;
            }
        }
        return last;
    }

    /**
     * まだ圧縮していないファイルを圧縮する。
     *
     * @return 圧縮したファイルがあったか
     */
    boolean compress() throws IOException {
        boolean compressed = false;
        for (RecordFile file : RecordFile.values()) {
            Path plain = dir.resolve(file.fileName());
            if (Files.isRegularFile(plain, LinkOption.NOFOLLOW_LINKS)) {
                compress(plain);
                compressed = true;
            }
        }
        return compressed;
    }

    /** 元に戻せることを確かめてから、元のファイルを消す。途中で止まっても、次に最初からやり直せる。 */
    private static void compress(Path plain) throws IOException {
        Path target = compressed(plain);
        Path temporary = temporary(target);
        try {
            byte[] original = writeCompressed(plain, temporary);
            byte[] restored;
            try (InputStream input = new GZIPInputStream(Files.newInputStream(temporary), BUFFER_SIZE)) {
                restored = copy(input, OutputStream.nullOutputStream());
            }
            if (!MessageDigest.isEqual(original, restored)) {
                throw new IOException("圧縮した内容が元と一致しません: " + plain);
            }
            Files.setLastModifiedTime(temporary, Files.getLastModifiedTime(plain));
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            Files.delete(plain);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static byte[] writeCompressed(Path source, Path target) throws IOException {
        try (InputStream input = Files.newInputStream(source);
                FileChannel channel = FileChannel.open(
                        target, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            GZIPOutputStream output = new GZIPOutputStream(Channels.newOutputStream(channel), BUFFER_SIZE);
            byte[] digest = copy(input, output);
            output.finish();
            // 元を消した後に電源が落ちても、圧縮した方が残るようにする
            channel.force(true);
            return digest;
        }
    }

    /** 写しながら、内容のハッシュを求める。大きなファイルの途中でも、止める合図があれば抜ける。 */
    private static byte[] copy(InputStream input, OutputStream output) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 は、どの Java にもある", e);
        }
        DigestInputStream source = new DigestInputStream(input, digest);
        byte[] buffer = new byte[BUFFER_SIZE];
        for (int length = source.read(buffer); length >= 0; length = source.read(buffer)) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("中断されました");
            }
            output.write(buffer, 0, length);
        }
        return digest.digest();
    }

    void delete() throws IOException {
        for (Path file : files()) {
            Files.delete(file);
        }
        try {
            Files.delete(dir);
        } catch (DirectoryNotEmptyException e) {
            // 人が置いたファイルは残す
        }
    }
}
