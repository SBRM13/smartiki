package net.gta5phone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.util.Identifier;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class RaceLobbyData {
    public static final int MAX_PLAYERS = 16;
    public static final int DEFAULT_BET = 1000;

    private static final String[] TEST_PLAYER_NAMES = new String[]{
            "SBRM13",
            "сьюзи",
            "ChapaClutch",
            "бульбенко",
            "филяндра",
            "rigo",
            "Gasvvv",
            "Вяч",
            "Ryto0",
            "BARVIKHA",
            "Мазелв",
            "SORRELL",
            "asperlove",
            "цитрус Реакци...",
            "shina chuvak"
    };

    // Exact model types detected from extracted скины.rar PNGs
    private static final boolean[] TEST_PLAYER_SLIM = new boolean[]{
            false, // 00: орааать.png
            true,  // 01: skin_1.png
            false, // 02: Мидл в костюме евгехи.png
            false, // 03: Гибрид.png
            true,  // 04: suitaluveee.png
            false, // 05: Скин Jimgold-а.png
            false, // 06: Jodah Scientist.png
            true,  // 07: Chimera.png
            true,  // 08: skin_8.png
            false, // 09: IvanCrimson.png
            false, // 10: Xavier.png
            false, // 11: Poukember.png
            false, // 12: Новогодний Пацан.png
            false, // 13: a.png
            false  // 14: ivlla.png
    };

    public static final SkinTextures STEVE_SKIN = new SkinTextures(
            Identifier.ofVanilla("textures/entity/player/wide/steve.png"),
            null,
            null,
            null,
            SkinTextures.Model.WIDE,
            true
    );

    public record LobbyPlayer(UUID uuid, String name, SkinTextures skinTextures, boolean host) {
    }

    private static final Map<UUID, LobbyPlayer> LOBBY_PLAYERS = new LinkedHashMap<>();
    private static final Set<UUID> INVITED_PLAYERS = new LinkedHashSet<>();

    private static final Map<UUID, LobbyPlayer> TEST_LOBBY_PLAYERS = new LinkedHashMap<>();
    private static final Set<UUID> TEST_INVITED_PLAYERS = new LinkedHashSet<>();
    private static final List<LobbyPlayer> TEST_SERVER_PLAYERS = buildTestPlayers();

    // Betting & helmet state (client-side for pre-race beach screen)
    private static final Map<UUID, Integer> BETS = new HashMap<>();
    private static int balance = 100000;
    private static boolean localHelmetOn = true;

    private RaceLobbyData() {
    }

    private static List<LobbyPlayer> buildTestPlayers() {
        List<LobbyPlayer> list = new ArrayList<>(TEST_PLAYER_NAMES.length);
        for (int i = 0; i < TEST_PLAYER_NAMES.length; i++) {
            String name = TEST_PLAYER_NAMES[i];
            UUID uuid = UUID.nameUUIDFromBytes(("gta5phone_test_" + i + "_" + name).getBytes(StandardCharsets.UTF_8));
            String texPath = String.format("textures/skins/skin_%02d.png", i);
            SkinTextures skin = new SkinTextures(
                    Identifier.of(Gta5PhoneClient.MOD_ID, texPath),
                    null,
                    null,
                    null,
                    TEST_PLAYER_SLIM[i] ? SkinTextures.Model.SLIM : SkinTextures.Model.WIDE,
                    true
            );
            list.add(new LobbyPlayer(uuid, name, skin, false));
        }
        return Collections.unmodifiableList(list);
    }

    private static Map<UUID, LobbyPlayer> lobbyMap(boolean testMode) {
        return testMode ? TEST_LOBBY_PLAYERS : LOBBY_PLAYERS;
    }

    private static Set<UUID> invitedSet(boolean testMode) {
        return testMode ? TEST_INVITED_PLAYERS : INVITED_PLAYERS;
    }

    public static void ensureHost(MinecraftClient client, boolean testMode) {
        if (client == null || client.player == null) {
            return;
        }
        ClientPlayerEntity player = client.player;
        UUID id = player.getUuid();
        String name = player.getName().getString();
        SkinTextures skin = resolveSkin(client, id, player.getSkinTextures());

        Map<UUID, LobbyPlayer> map = lobbyMap(testMode);
        if (map.isEmpty()) {
            map.put(id, new LobbyPlayer(id, name, skin, true));
        } else if (map.containsKey(id)) {
            LobbyPlayer existing = map.get(id);
            map.put(id, new LobbyPlayer(id, name, skin, existing.host()));
        } else {
            map.put(id, new LobbyPlayer(id, name, skin, false));
        }
    }

    public static List<LobbyPlayer> getLobbyPlayers(boolean testMode) {
        return new ArrayList<>(lobbyMap(testMode).values());
    }

    public static void addLobbyPlayer(LobbyPlayer player, boolean testMode) {
        if (player == null) {
            return;
        }
        Map<UUID, LobbyPlayer> map = lobbyMap(testMode);
        if (!map.containsKey(player.uuid()) && map.size() < MAX_PLAYERS) {
            map.put(player.uuid(), player);
        }
    }

    public static boolean removeLobbyPlayer(UUID uuid, boolean testMode) {
        if (uuid == null) {
            return false;
        }
        Map<UUID, LobbyPlayer> map = lobbyMap(testMode);
        LobbyPlayer target = map.get(uuid);
        if (target == null || target.host()) {
            return false;
        }
        map.remove(uuid);
        invitedSet(testMode).remove(uuid);
        BETS.remove(uuid);
        return true;
    }

    public static void invitePlayer(UUID uuid, boolean testMode) {
        if (uuid != null) {
            invitedSet(testMode).add(uuid);
        }
    }

    public static boolean isInvited(UUID uuid, boolean testMode) {
        return uuid != null && invitedSet(testMode).contains(uuid);
    }

    public static Set<UUID> getInvitedPlayers(boolean testMode) {
        return Collections.unmodifiableSet(invitedSet(testMode));
    }

    public static int getBet(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        return BETS.getOrDefault(uuid, 0);
    }

    public static void setBet(UUID uuid, int amount) {
        if (uuid == null) {
            return;
        }
        int clamped = Math.max(0, Math.min(balance, amount));
        BETS.put(uuid, clamped);
    }

    public static int getTotalBets() {
        int sum = 0;
        for (int v : BETS.values()) {
            sum += v;
        }
        return sum;
    }

    public static int getBalance() {
        return balance;
    }

    public static void resetBets() {
        BETS.clear();
    }

    public static boolean isLocalHelmetOn() {
        return localHelmetOn;
    }

    public static void toggleLocalHelmet() {
        localHelmetOn = !localHelmetOn;
    }

    public static List<LobbyPlayer> getServerPlayers(MinecraftClient client, boolean testMode) {
        if (testMode) {
            return new ArrayList<>(TEST_SERVER_PLAYERS);
        }

        List<LobbyPlayer> result = new ArrayList<>();
        if (client == null) {
            return result;
        }

        UUID selfId = (client.player != null) ? client.player.getUuid() : null;
        ClientPlayNetworkHandler handler = client.getNetworkHandler();
        if (handler != null) {
            for (PlayerListEntry entry : handler.getPlayerList()) {
                if (entry == null || entry.getProfile() == null) {
                    continue;
                }
                UUID uuid = entry.getProfile().getId();
                String name = entry.getProfile().getName();
                if (uuid == null || name == null || name.isBlank()) {
                    continue;
                }
                SkinTextures skin = entry.getSkinTextures();
                if (skin == null) {
                    skin = DefaultSkinHelper.getSkinTextures(uuid);
                }
                boolean isHost = uuid.equals(selfId);
                result.add(new LobbyPlayer(uuid, name, skin, isHost));
            }
        }

        if (result.isEmpty() && client.player != null) {
            UUID uuid = client.player.getUuid();
            result.add(new LobbyPlayer(
                    uuid,
                    client.player.getName().getString(),
                    resolveSkin(client, uuid, client.player.getSkinTextures()),
                    true
            ));
        }

        result.sort(Comparator.comparing(p -> p.name().toLowerCase()));
        return result;
    }

    public static SkinTextures resolveSkin(MinecraftClient client, UUID uuid, SkinTextures fallback) {
        if (client != null && client.getNetworkHandler() != null && uuid != null) {
            PlayerListEntry entry = client.getNetworkHandler().getPlayerListEntry(uuid);
            if (entry != null && entry.getSkinTextures() != null) {
                return entry.getSkinTextures();
            }
        }
        if (fallback != null) {
            return fallback;
        }
        return DefaultSkinHelper.getSkinTextures(uuid != null ? uuid : UUID.randomUUID());
    }
}
