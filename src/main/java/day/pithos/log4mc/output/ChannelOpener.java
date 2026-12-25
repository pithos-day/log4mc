package day.pithos.log4mc.output;

import java.io.IOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** 読み書きできるファイルを、なければ作って開く。テストで書き込みの失敗を起こすために差し替える。 */
@FunctionalInterface
interface ChannelOpener {
    ChannelOpener DEFAULT = path ->
            Files.newByteChannel(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);

    SeekableByteChannel open(Path path) throws IOException;
}
