package net.gta5phone;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;

public class Gta5PhoneMod implements ModInitializer {
    public static final String MOD_ID = "gta5phone";

    @Override
    public void onInitialize() {
        // Protect all blocks inside the generated race arena from breaking
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            return !RaceTrackManager.isProtected(pos);
        });

        ServerTickEvents.END_SERVER_TICK.register(RaceTrackManager::tickServer);
    }
}
