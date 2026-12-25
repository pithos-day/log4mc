package day.pithos.log4mc.output;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/** 行の単位で追記するファイル。途中まで書けた行を、次に書く前に取り除く。 */
final class JsonlFile implements Closeable {
    private static final byte[] NEWLINE = {'\n'};

    private final SeekableByteChannel channel;
    /** 完全な行の終わり。これより後ろは、書きかけの断片。 */
    private long end;
    private long lines;
    private boolean hadBrokenTail;
    private boolean dirty;

    private JsonlFile(SeekableByteChannel channel) {
        this.channel = channel;
    }

    static JsonlFile open(Path path, ChannelOpener opener) throws IOException {
        SeekableByteChannel channel = opener.open(path);
        JsonlFile file = new JsonlFile(channel);
        try {
            file.scan();
            return file;
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }
    }

    /** 既にある行を数え、前の書き込みが途中で終わっていれば直す。 */
    private void scan() throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(64 * 1024);
        long offset = 0;
        while (channel.read(buffer.clear()) >= 0) {
            buffer.flip();
            while (buffer.hasRemaining()) {
                offset++;
                if (buffer.get() == '\n') {
                    lines++;
                    end = offset;
                }
            }
        }
        if (offset == end) {
            return;
        }
        ByteBuffer tail = ByteBuffer.allocate(Math.toIntExact(offset - end));
        channel.position(end);
        while (tail.hasRemaining() && channel.read(tail) >= 0) {
            // 末尾まで読む
        }
        if (Json.isObject(new String(tail.array(), StandardCharsets.UTF_8))) {
            // 改行だけが書けていない
            long complete = end;
            end = offset;
            try {
                append(NEWLINE, 1);
            } catch (IOException e) {
                end = complete;
                throw e;
            }
        } else {
            channel.truncate(end);
            hadBrokenTail = true;
        }
    }

    /** 全部書けたときだけ行数に数える。失敗したら、同じ内容で呼び直してよい。 */
    void append(byte[] bytes, int rows) throws IOException {
        if (dirty) {
            channel.truncate(end);
            dirty = false;
        }
        channel.position(end);
        dirty = true;
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
        dirty = false;
        end += bytes.length;
        lines += rows;
    }

    /** 失敗した書き込みの断片が残っていれば取り除く。 */
    void discardPartial() throws IOException {
        if (dirty) {
            channel.truncate(end);
            dirty = false;
        }
    }

    long lines() {
        return lines;
    }

    /** 開いたときに、JSON として読めない末尾を取り除いたか。 */
    boolean hadBrokenTail() {
        return hadBrokenTail;
    }

    @Override
    public void close() throws IOException {
        channel.close();
    }
}
