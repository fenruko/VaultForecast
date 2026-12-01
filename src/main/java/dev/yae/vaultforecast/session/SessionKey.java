package dev.yae.vaultforecast.session;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.storage.LevelResource;

import java.util.Locale;
import java.util.Optional;

public final class SessionKey {
    public static Optional<String> current(Minecraft client) {
        IntegratedServer server = client.getSingleplayerServer();
        if (server != null) {
            String folder = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
            return Optional.of("singleplayer/" + folder);
        }

        ServerData entry = client.getCurrentServer();
        if (entry != null) {
            return Optional.of("multiplayer/" + entry.ip.toLowerCase(Locale.ROOT));
        }

        return Optional.empty();
    }

    public static String fileName(String key) {
        StringBuilder safe = new StringBuilder(key.length());
        for (char character : key.toCharArray()) {
            safe.append(isSafe(character) ? character : '_');
        }

        return "%s-%08x.nbt".formatted(trim(safe.toString()), key.hashCode());
    }

    private static boolean isSafe(char character) {
        return (character >= 'a' && character <= 'z')
                || (character >= 'A' && character <= 'Z')
                || (character >= '0' && character <= '9')
                || character == '.' || character == '-';
    }

    private static String trim(String text) {
        return text.length() <= 64 ? text : text.substring(0, 64);
    }

    private SessionKey() {
    }
}
