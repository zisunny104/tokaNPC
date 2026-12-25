package dev.toka.npc.look;

import cn.nukkit.entity.data.Skin;
import dev.toka.npc.util.Note;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Reads player skins. Whatever goes wrong, the result is a skin the core accepts: spawning with an invalid one throws. */
final class SkinLoader {
    private static final int MAX_FILE = 1024 * 1024;
    private static final long PNG = 0x89504E470D0A1A0AL;
    private static Skin wide, slim;

    private SkinLoader() {}

    /** @param file the name written in the pack, empty for the built-in skin */
    static Skin load(Path folder, String file, boolean slimArms, Consumer<Note> warn) {
        if (file.isEmpty()) return builtIn(slimArms);
        try {
            if (!file.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,63}")) throw new IOException("name");
            Path path = folder.resolve(file);
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("missing");
            if (Files.size(path) > MAX_FILE) throw new IOException("> 1 MiB");
            Skin skin = skin(decode(Files.readAllBytes(path)), slimArms);
            if (!skin.isValid()) throw new IOException("invalid");
            return skin;
        } catch (IOException | RuntimeException unusable) {
            warn.accept(new Note("warn.skin", file, unusable.getMessage()));
            return builtIn(slimArms);
        }
    }

    /** The size is read from the header first, so a huge picture is never decoded. */
    private static BufferedImage decode(byte[] bytes) throws IOException {
        if (bytes.length < 24 || ByteBuffer.wrap(bytes).getLong() != PNG) throw new IOException("PNG");
        int width = ByteBuffer.wrap(bytes, 16, 4).getInt(), height = ByteBuffer.wrap(bytes, 20, 4).getInt();
        if (width != height || width != 64 && width != 128) throw new IOException(width + "x" + height);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null || image.getWidth() != width || image.getHeight() != height) throw new IOException("PNG");
        return image;
    }

    static Skin skin(BufferedImage image, boolean slimArms) {
        var skin = new Skin();
        skin.setSkinData(image);
        skin.setSkinResourcePatch(slimArms ? Skin.GEOMETRY_CUSTOM_SLIM : Skin.GEOMETRY_CUSTOM);
        skin.setArmSize(slimArms ? "slim" : "wide");
        // The client replaces a skin that comes without its model with a default character.
        skin.setGeometryData(HumanoidModel.json(slimArms));
        skin.generateSkinId("tokaNPC");
        return skin;
    }

    private static synchronized Skin builtIn(boolean slimArms) {
        if (wide == null) {
            BufferedImage image;
            try (var stream = SkinLoader.class.getResourceAsStream("/skins/default.png")) {
                if (stream == null) throw new IOException("default.png");
                image = decode(stream.readAllBytes());
            } catch (IOException | RuntimeException missing) {
                image = plain();
            }
            wide = skin(image, false);
            slim = skin(image, true);
        }
        return slimArms ? slim : wide;
    }

    /** One colour, for a jar whose picture cannot be read. */
    static BufferedImage plain() {
        var image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        graphics.setColor(new Color(62, 124, 138));
        graphics.fillRect(0, 0, 64, 64);
        graphics.dispose();
        return image;
    }
}
