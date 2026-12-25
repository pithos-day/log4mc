package day.pithos.log4mc.output;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Path;

/** 切り替えに応じて、書き込みを途中で失敗させたり止めたりする。 */
final class FaultyDisk implements ChannelOpener {
    volatile boolean full;
    volatile boolean hung;

    @Override
    public SeekableByteChannel open(Path path) throws IOException {
        SeekableByteChannel real = ChannelOpener.DEFAULT.open(path);
        return new SeekableByteChannel() {
            @Override
            public int write(ByteBuffer source) throws IOException {
                while (hung) {
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException e) {
                        throw new IOException("中断された", e);
                    }
                }
                if (full) {
                    // 満杯のディスクと同じように、半分だけ書けてから失敗する
                    ByteBuffer half = source.slice(source.position(), source.remaining() / 2);
                    real.write(half);
                    throw new IOException("デバイスに空き領域がありません");
                }
                return real.write(source);
            }

            @Override
            public int read(ByteBuffer target) throws IOException {
                return real.read(target);
            }

            @Override
            public long position() throws IOException {
                return real.position();
            }

            @Override
            public SeekableByteChannel position(long position) throws IOException {
                real.position(position);
                return this;
            }

            @Override
            public long size() throws IOException {
                return real.size();
            }

            @Override
            public SeekableByteChannel truncate(long size) throws IOException {
                real.truncate(size);
                return this;
            }

            @Override
            public boolean isOpen() {
                return real.isOpen();
            }

            @Override
            public void close() throws IOException {
                real.close();
            }
        };
    }
}
