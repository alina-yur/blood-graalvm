package demo.blood;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

final class TerminalImage {
    private TerminalImage() {}

    static void append(StringBuilder text, int columns, int rows, int width, int height,
                       int[] colors) throws IOException {
        byte[] png = png(width, height, colors);
        text.append("\033]1337;File=inline=1;size=").append(png.length)
                .append(";width=").append(columns).append(";height=").append(rows)
                .append(";preserveAspectRatio=0:").append(Base64.getEncoder().encodeToString(png)).append('\007');
    }

    private static byte[] png(int width, int height, int[] colors) throws IOException {
        var compressed = new ByteArrayOutputStream();
        var deflater = new Deflater(Deflater.BEST_SPEED);
        byte[] row = new byte[1 + width * 3]; // First byte is the PNG row filter (none).
        try (var stream = new DeflaterOutputStream(compressed, deflater)) {
            int offset = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 1; x < row.length; x += 3) {
                    int color = colors[offset++];
                    row[x] = (byte) (color >> 16);
                    row[x + 1] = (byte) (color >> 8);
                    row[x + 2] = (byte) color;
                }
                stream.write(row);
            }
        } finally {
            deflater.end();
        }

        var image = new ByteArrayOutputStream();
        var out = new DataOutputStream(image);
        out.writeLong(0x89504e470d0a1a0aL);
        var header = new ByteArrayOutputStream(13);
        var data = new DataOutputStream(header);
        data.writeInt(width);
        data.writeInt(height);
        data.writeByte(8); // Bits per channel.
        data.writeByte(2); // RGB.
        data.write(new byte[3]); // Deflate, standard filtering, no interlace.
        chunk(out, "IHDR", header.toByteArray());
        chunk(out, "IDAT", compressed.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return image.toByteArray();
    }

    private static void chunk(DataOutputStream out, String type, byte[] data) throws IOException {
        byte[] tag = type.getBytes(StandardCharsets.US_ASCII);
        var crc = new CRC32();
        crc.update(tag);
        crc.update(data);
        out.writeInt(data.length);
        out.write(tag);
        out.write(data);
        out.writeInt((int) crc.getValue());
    }
}
