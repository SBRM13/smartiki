package net.gta5phone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.gta5phone.RaceLobbyData.LobbyPlayer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Pre-race betting screen styled after image_eab082.jpg:
 * - Real live Minecraft beach world in the background (with beach_bg.png fallback)
 * - Dark navy-blue "СТАВКИ" / "ПЕРСОНАЖ" headers on elevated Z (never covered by models)
 * - Models strictly clipped inside the right "ПЕРСОНАЖ" area, facing FRONT in 3/4 view
 * - Smooth horizontal camera lerp on Left/Right arrows
 * - Bet input (default 1000) + -/+ controls
 * - Helmet toggle when inspecting yourself
 * - 30-second timer in bottom-right corner
 */
public class RaceBettingScreen extends Screen {
    private static final Identifier BEACH_BG = Identifier.of(Gta5PhoneClient.MOD_ID, "textures/gui/beach_bg.png");

    private static final int NAVY_HEADER = 0xEE153458;
    private static final int NAVY_ACCENT = 0xFF2B6CB0;
    private static final int PANEL_BG = 0xE60B1626;
    private static final int DIVIDER = 0x33FFFFFF;
    private static final int TEXT_WHITE = 0xFFF8FAFC;
    private static final int TEXT_MUTED = 0xFFCBD5E1;
    private static final int TEXT_GREEN = 0xFF4ADE80;

    private final boolean testMode;
    private final List<LobbyPlayer> players = new ArrayList<>();
    private final UUID localUuid;

    private int focusedIndex = 0;
    private float cameraIndex = 0.0f;

    private TextFieldWidget betField;
    private int currentDraftBet = RaceLobbyData.DEFAULT_BET;

    private float timerSeconds = 30.0f;
    private boolean startingRace = false;
    private float fadeToBlack = 0.0f;
    private boolean previousHudHidden = false;
    private long lastNanos = System.nanoTime();

    // Cached layout rects
    private int prevBtnX, prevBtnY, prevBtnW, prevBtnH;
    private int nextBtnX, nextBtnY, nextBtnW, nextBtnH;
    private int minusBtnX, minusBtnY, minusBtnW, minusBtnH;
    private int plusBtnX, plusBtnY, plusBtnW, plusBtnH;
    private int placeBetBtnX, placeBetBtnY, placeBetBtnW, placeBetBtnH;
    private int helmetBtnX, helmetBtnY, helmetBtnW, helmetBtnH;
    private int panelX, panelY, panelW;
    private int charAreaX, charAreaY, charAreaW, charAreaH;
    private int timerX, timerY, timerW, timerH;

    public RaceBettingScreen(boolean testMode) {
        super(Text.literal("Ставки — Подготовка к гонке"));
        this.testMode = testMode;
        MinecraftClient client = MinecraftClient.getInstance();
        this.localUuid = (client != null && client.player != null) ? client.player.getUuid() : null;
    }

    @Override
    protected void init() {
        super.init();
        MinecraftClient client = this.client != null ? this.client : MinecraftClient.getInstance();
        if (client != null && client.options != null) {
            previousHudHidden = client.options.hudHidden;
            client.options.hudHidden = true; // Hide hotbar, crosshair, and hand
        }
        RaceLobbyData.ensureHost(client, testMode);
        this.players.clear();
        this.players.addAll(RaceLobbyData.getLobbyPlayers(testMode));

        // Build real Minecraft beach & point camera at ocean if running integrated server
        if (client != null && client.getServer() != null && client.player != null) {
            MinecraftServer server = client.getServer();
            UUID uuid = client.player.getUuid();
            server.execute(() -> {
                ServerPlayerEntity sp = server.getPlayerManager().getPlayer(uuid);
                if (sp != null) {
                    RaceTrackManager.ensureBeachAndPositionPlayer(server, sp);
                }
            });
        }

        int selfIdx = 0;
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).uuid().equals(localUuid)) {
                selfIdx = i;
                break;
            }
        }
        this.focusedIndex = selfIdx;
        this.cameraIndex = selfIdx;

        computeLayout();

        betField = new TextFieldWidget(
                this.textRenderer,
                panelX + 34, panelY + 56, panelW - 68, 16,
                Text.literal("Ставка")
        );
        betField.setMaxLength(7);
        betField.setText(String.valueOf(currentDraftBet));
        betField.setChangedListener(text -> {
            String digits = text.replaceAll("[^0-9]", "");
            if (!digits.equals(text)) {
                betField.setText(digits);
                return;
            }
            if (digits.isEmpty()) {
                currentDraftBet = 0;
            } else {
                try {
                    currentDraftBet = Math.min(RaceLobbyData.getBalance(), Integer.parseInt(digits));
                } catch (NumberFormatException ignored) {
                    currentDraftBet = RaceLobbyData.DEFAULT_BET;
                }
            }
        });
        this.addDrawableChild(betField);
    }

    @Override
    public void removed() {
        MinecraftClient client = this.client != null ? this.client : MinecraftClient.getInstance();
        if (client != null && client.options != null) {
            client.options.hudHidden = previousHudHidden;
        }
        super.removed();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private void computeLayout() {
        panelX = Math.max(16, this.width / 24);
        panelY = 46;
        panelW = Math.min(196, Math.max(154, Math.round(this.width * 0.30f)));

        prevBtnX = panelX + 6;
        prevBtnY = panelY + 21;
        prevBtnW = 16;
        prevBtnH = 16;

        nextBtnX = panelX + panelW - 22;
        nextBtnY = panelY + 21;
        nextBtnW = 16;
        nextBtnH = 16;

        minusBtnX = panelX + 8;
        minusBtnY = panelY + 56;
        minusBtnW = 22;
        minusBtnH = 16;

        plusBtnX = panelX + panelW - 30;
        plusBtnY = panelY + 56;
        plusBtnW = 22;
        plusBtnH = 16;

        placeBetBtnX = panelX + 8;
        placeBetBtnY = panelY + 78;
        placeBetBtnW = panelW - 16;
        placeBetBtnH = 18;

        helmetBtnX = panelX + 8;
        helmetBtnY = panelY + 150;
        helmetBtnW = panelW - 16;
        helmetBtnH = 19;

        // Timer rect (bottom-right)
        timerW = 86;
        timerH = 30;
        timerX = this.width - timerW - 16;
        timerY = this.height - timerH - 12;

        // Strict character showcase region (right of BETS panel, below header, ABOVE timer)
        charAreaX = panelX + panelW + 8;
        charAreaY = panelY + 18;
        charAreaW = Math.max(80, this.width - charAreaX - 16);
        charAreaH = Math.max(80, timerY - charAreaY - 18);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = this.client != null ? this.client : MinecraftClient.getInstance();
        if (client != null && client.world != null) {
            // Live 3D Minecraft beach scene! Subtle gradient at top for crisp text legibility.
            context.fillGradient(0, 0, this.width, 58, 0x70061224, 0x00061224);
            context.fillGradient(0, this.height - 46, this.width, this.height, 0x00061224, 0x44061224);
        } else {
            // Fallback static beach image only if world is unavailable
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            context.drawTexture(BEACH_BG, 0, 0, this.width, this.height, 0, 0, 1280, 720, 1280, 720);
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float dt = (now - lastNanos) / 1_000_000_000.0f;
        lastNanos = now;
        if (dt < 0.0f) dt = 0.0f;
        if (dt > 0.05f) dt = 0.05f;

        computeLayout();

        // Smooth horizontal camera lerp toward focused player
        cameraIndex += (focusedIndex - cameraIndex) * Math.min(1.0f, dt * 8.0f);

        if (!startingRace) {
            timerSeconds = Math.max(0.0f, timerSeconds - dt);
            if (timerSeconds <= 0.0f) {
                startingRace = true;
                PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.15f, 0.8f);
            }
        } else {
            fadeToBlack = Math.min(1.0f, fadeToBlack + dt * 1.4f);
            if (fadeToBlack >= 1.0f) {
                MinecraftClient client = this.client != null ? this.client : MinecraftClient.getInstance();
                if (client != null) {
                    int lobbyCount = Math.max(1, players.size());
                    client.setScreen(null);
                    RaceSessionClient.beginRaceFromBetting(client, lobbyCount, testMode);
                }
                return;
            }
        }

        // 1. Live Minecraft beach background (no blur!)
        this.renderBackground(context, mouseX, mouseY, delta);

        // 2. Render 3D player row STRICTLY clipped inside right "ПЕРСОНАЖ" area
        renderPlayersRowClipped(context);

        // 3. Draw ALL UI panels on elevated Z so 3D models never overlap panels or timer
        MatrixStack uiMatrices = context.getMatrices();
        uiMatrices.push();
        uiMatrices.translate(0.0f, 0.0f, 300.0f);

        renderHeaderAndBetPanel(context, mouseX, mouseY);
        renderFocusedNameplate(context);
        renderTimerCorner(context);

        if (betField != null) {
            betField.setX(panelX + 34);
            betField.setY(panelY + 56);
            betField.setWidth(panelW - 68);
            betField.render(context, mouseX, mouseY, delta);
        }

        // Black transition overlay at end of 30s timer
        if (fadeToBlack > 0.001f) {
            int alpha = Math.round(fadeToBlack * 255.0f);
            context.fill(0, 0, this.width, this.height, (alpha << 24) | 0x000000);
            if (fadeToBlack > 0.45f) {
                drawCenteredScaledText(context, "ЗАГРУЗКА ТРАССЫ...", this.width / 2.0f, this.height / 2.0f - 4, 1.3f, TEXT_WHITE, true);
            }
        }
        uiMatrices.pop();
    }

    private void renderPlayersRowClipped(DrawContext context) {
        if (players.isEmpty()) {
            return;
        }
        int focusCenterX = charAreaX + charAreaW / 2;
        int modelCenterY = charAreaY + Math.round(charAreaH * 0.56f);
        float spacing = Math.max(82.0f, charAreaW * 0.34f);

        // Scissor guarantees no model ever draws over the BETS panel or timer
        context.enableScissor(charAreaX, charAreaY, charAreaX + charAreaW, charAreaY + charAreaH);
        for (int i = 0; i < players.size(); i++) {
            float rel = i - cameraIndex;
            if (Math.abs(rel) > 2.4f) {
                continue;
            }
            LobbyPlayer p = players.get(i);
            int screenX = Math.round(focusCenterX + rel * spacing);
            boolean isFocused = (i == focusedIndex);

            // Isometric 3/4 view facing FRONT toward camera (yaw=0 is front!)
            // Side characters angle slightly toward center for natural GTA lineup depth
            float facingYaw = MathHelper.clamp(-rel * 20.0f, -24.0f, 24.0f);
            float scale = isFocused
                    ? Math.min(62.0f, charAreaH * 0.42f)
                    : Math.min(50.0f, charAreaH * 0.34f);
            int depthYOffset = isFocused ? 0 : Math.round(Math.abs(rel) * 6.0f);

            boolean isSelf = p.uuid().equals(localUuid);
            boolean showHelmet = isSelf && RaceLobbyData.isLocalHelmetOn();

            // Subtle ground contact shadow
            int sw = Math.round(scale * 0.52f);
            int sy = modelCenterY + depthYOffset + Math.round(scale * 0.96f);
            context.fill(screenX - sw, sy, screenX + sw, sy + 4, 0x44000000);

            PlayerSkinModelRenderer.render(
                    context,
                    p.skinTextures(),
                    screenX,
                    modelCenterY + depthYOffset,
                    scale,
                    facingYaw,
                    0.0f,
                    showHelmet,
                    -8.0f
            );
        }
        context.disableScissor();
    }

    private void renderFocusedNameplate(DrawContext context) {
        if (players.isEmpty()) {
            return;
        }
        LobbyPlayer focused = players.get(MathHelper.clamp(focusedIndex, 0, players.size() - 1));
        int focusCenterX = charAreaX + charAreaW / 2;
        int tagY = charAreaY + charAreaH + 2;
        String tag = focused.name();
        int tw = this.textRenderer.getWidth(tag) + 16;
        context.fill(focusCenterX - tw / 2, tagY, focusCenterX + tw / 2, tagY + 14, NAVY_HEADER);
        context.fill(focusCenterX - tw / 2, tagY, focusCenterX + tw / 2, tagY + 1, NAVY_ACCENT);
        drawCenteredScaledText(context, tag, focusCenterX, tagY + 3.5f, 0.85f, TEXT_WHITE, true);
    }

    private void renderHeaderAndBetPanel(DrawContext context, int mouseX, int mouseY) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(panelX, 13, 0);
        m.scale(1.45f, 1.45f, 1.0f);
        context.drawText(this.textRenderer, "Гонка — Ставки", 0, 0, TEXT_WHITE, true);
        m.pop();

        drawScaledText(context, "Стрелочки ← → — осмотреть игроков  •  Шлем доступен на своём персонаже",
                panelX, 30, 0.72f, 0xFFE2E8F0, true);

        // Right-side "ПЕРСОНАЖ" navy header strip
        context.fill(charAreaX, panelY, charAreaX + charAreaW, panelY + 16, NAVY_HEADER);
        drawCenteredScaledText(context, "ПЕРСОНАЖ", charAreaX + charAreaW / 2.0f, panelY + 4.5f, 0.80f, TEXT_WHITE, true);

        // Left "СТАВКИ" panel
        LobbyPlayer focused = players.isEmpty() ? null : players.get(MathHelper.clamp(focusedIndex, 0, players.size() - 1));
        boolean isSelf = focused != null && focused.uuid().equals(localUuid);
        int panelH = isSelf ? 176 : 146;
        context.fill(panelX, panelY, panelX + panelW, panelY + panelH, PANEL_BG);
        context.fill(panelX, panelY, panelX + panelW, panelY + 16, NAVY_HEADER);
        drawCenteredScaledText(context, "СТАВКИ", panelX + panelW / 2.0f, panelY + 4.5f, 0.80f, TEXT_WHITE, true);

        boolean hovPrev = isInside(mouseX, mouseY, prevBtnX, prevBtnY, prevBtnW, prevBtnH);
        boolean hovNext = isInside(mouseX, mouseY, nextBtnX, nextBtnY, nextBtnW, nextBtnH);
        context.fill(prevBtnX, prevBtnY, prevBtnX + prevBtnW, prevBtnY + prevBtnH, hovPrev ? NAVY_ACCENT : 0xFF1F2D42);
        context.fill(nextBtnX, nextBtnY, nextBtnX + nextBtnW, nextBtnY + nextBtnH, hovNext ? NAVY_ACCENT : 0xFF1F2D42);
        drawCenteredScaledText(context, "<", prevBtnX + prevBtnW / 2.0f, prevBtnY + 4.5f, 0.80f, TEXT_WHITE, true);
        drawCenteredScaledText(context, ">", nextBtnX + nextBtnW / 2.0f, nextBtnY + 4.5f, 0.80f, TEXT_WHITE, true);
        String focusName = focused != null ? focused.name() : "—";
        drawCenteredScaledText(context, focusName, panelX + panelW / 2.0f, prevBtnY + 4.5f, 0.80f, TEXT_WHITE, true);
        context.fill(panelX + 4, panelY + 41, panelX + panelW - 4, panelY + 42, DIVIDER);

        drawScaledText(context, "Ваша ставка ($)", panelX + 8, panelY + 45, 0.68f, TEXT_MUTED, false);

        boolean hovMin = isInside(mouseX, mouseY, minusBtnX, minusBtnY, minusBtnW, minusBtnH);
        boolean hovPlus = isInside(mouseX, mouseY, plusBtnX, plusBtnY, plusBtnW, plusBtnH);
        context.fill(minusBtnX, minusBtnY, minusBtnX + minusBtnW, minusBtnY + minusBtnH, hovMin ? NAVY_ACCENT : 0xFF1F2D42);
        context.fill(plusBtnX, plusBtnY, plusBtnX + plusBtnW, plusBtnY + plusBtnH, hovPlus ? NAVY_ACCENT : 0xFF1F2D42);
        drawCenteredScaledText(context, "-", minusBtnX + minusBtnW / 2.0f, minusBtnY + 4.5f, 0.90f, TEXT_WHITE, true);
        drawCenteredScaledText(context, "+", plusBtnX + plusBtnW / 2.0f, plusBtnY + 4.5f, 0.85f, TEXT_WHITE, true);

        boolean hovBet = isInside(mouseX, mouseY, placeBetBtnX, placeBetBtnY, placeBetBtnW, placeBetBtnH);
        context.fill(placeBetBtnX, placeBetBtnY, placeBetBtnX + placeBetBtnW, placeBetBtnY + placeBetBtnH,
                hovBet ? 0xFF2563EB : NAVY_ACCENT);
        drawCenteredScaledText(context, "Поставить " + currentDraftBet + " $",
                placeBetBtnX + placeBetBtnW / 2.0f, placeBetBtnY + 5.0f, 0.74f, TEXT_WHITE, true);

        int curBet = focused != null ? RaceLobbyData.getBet(focused.uuid()) : 0;
        drawRow(context, panelX + 6, panelY + 102, panelW - 12, "На этого игрока", curBet + " $", TEXT_GREEN);
        drawRow(context, panelX + 6, panelY + 116, panelW - 12, "Общая сумма ставок", RaceLobbyData.getTotalBets() + " $", TEXT_WHITE);
        drawRow(context, panelX + 6, panelY + 130, panelW - 12, "Баланс", RaceLobbyData.getBalance() + " $", TEXT_MUTED);

        if (isSelf) {
            boolean helmetOn = RaceLobbyData.isLocalHelmetOn();
            boolean hovH = isInside(mouseX, mouseY, helmetBtnX, helmetBtnY, helmetBtnW, helmetBtnH);
            int hBg = hovH ? 0xFF0E7490 : (helmetOn ? 0xFF155E75 : 0xFF1F2D42);
            context.fill(helmetBtnX, helmetBtnY, helmetBtnX + helmetBtnW, helmetBtnY + helmetBtnH, hBg);
            context.fill(helmetBtnX, helmetBtnY, helmetBtnX + helmetBtnW, helmetBtnY + 1, 0x55FFFFFF);
            String hText = helmetOn ? "Снять шлем" : "Надеть шлем";
            drawCenteredScaledText(context, hText, helmetBtnX + helmetBtnW / 2.0f, helmetBtnY + 5.5f, 0.76f, TEXT_WHITE, true);
        }
    }

    private void drawRow(DrawContext context, int x, int y, int w, String label, String val, int valColor) {
        context.fill(x, y + 12, x + w, y + 13, DIVIDER);
        drawScaledText(context, label, x + 2, y + 2.5f, 0.64f, TEXT_MUTED, false);
        int vw = Math.round(this.textRenderer.getWidth(val) * 0.66f);
        drawScaledText(context, val, x + w - vw - 2, y + 2.5f, 0.66f, valColor, false);
    }

    private void renderTimerCorner(DrawContext context) {
        int sec = Math.max(0, (int) Math.ceil(timerSeconds));
        String timeText = String.format("0:%02d", sec);
        context.fill(timerX, timerY, timerX + timerW, timerY + timerH, 0xEE0A1220);
        context.fill(timerX, timerY, timerX + timerW, timerY + 2, sec <= 5 ? 0xFFEF4444 : NAVY_ACCENT);
        drawCenteredScaledText(context, "СТАРТ ЧЕРЕЗ", timerX + timerW / 2.0f, timerY + 4, 0.56f, TEXT_MUTED, false);
        int tCol = sec <= 5 ? 0xFFF87171 : TEXT_WHITE;
        drawCenteredScaledText(context, timeText, timerX + timerW / 2.0f, timerY + 13, 1.25f, tCol, true);
    }

    private void shiftFocus(int delta) {
        if (players.isEmpty()) {
            return;
        }
        focusedIndex = (focusedIndex + delta + players.size()) % players.size();
        PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.0f, 0.6f);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && !startingRace) {
            if (isInside(mouseX, mouseY, prevBtnX, prevBtnY, prevBtnW, prevBtnH)) {
                shiftFocus(-1);
                return true;
            }
            if (isInside(mouseX, mouseY, nextBtnX, nextBtnY, nextBtnW, nextBtnH)) {
                shiftFocus(1);
                return true;
            }
            if (isInside(mouseX, mouseY, minusBtnX, minusBtnY, minusBtnW, minusBtnH)) {
                currentDraftBet = Math.max(0, currentDraftBet - 250);
                if (betField != null) betField.setText(String.valueOf(currentDraftBet));
                PhoneSounds.play(PhoneSounds.PHONE_NAV, 0.9f, 0.55f);
                return true;
            }
            if (isInside(mouseX, mouseY, plusBtnX, plusBtnY, plusBtnW, plusBtnH)) {
                currentDraftBet = Math.min(RaceLobbyData.getBalance(), currentDraftBet + 250);
                if (betField != null) betField.setText(String.valueOf(currentDraftBet));
                PhoneSounds.play(PhoneSounds.PHONE_NAV, 1.1f, 0.55f);
                return true;
            }
            if (isInside(mouseX, mouseY, placeBetBtnX, placeBetBtnY, placeBetBtnW, placeBetBtnH)) {
                if (!players.isEmpty()) {
                    LobbyPlayer focused = players.get(focusedIndex);
                    RaceLobbyData.setBet(focused.uuid(), currentDraftBet);
                    PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.05f, 0.7f);
                }
                return true;
            }
            LobbyPlayer focused = players.isEmpty() ? null : players.get(focusedIndex);
            if (focused != null && focused.uuid().equals(localUuid)
                    && isInside(mouseX, mouseY, helmetBtnX, helmetBtnY, helmetBtnW, helmetBtnH)) {
                RaceLobbyData.toggleLocalHelmet();
                PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.0f, 0.65f);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!startingRace) {
            if (keyCode == GLFW.GLFW_KEY_LEFT) {
                shiftFocus(-1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_RIGHT) {
                shiftFocus(1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                if (!players.isEmpty()) {
                    RaceLobbyData.setBet(players.get(focusedIndex).uuid(), currentDraftBet);
                    PhoneSounds.play(PhoneSounds.PHONE_SELECT, 1.05f, 0.7f);
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.close();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void drawScaledText(DrawContext context, String text, float x, float y, float scale, int color, boolean shadow) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(x, y, 0.0f);
        m.scale(scale, scale, 1.0f);
        context.drawText(this.textRenderer, text, 0, 0, color, shadow);
        m.pop();
    }

    private void drawCenteredScaledText(DrawContext context, String text, float centerX, float y, float scale, int color, boolean shadow) {
        MatrixStack m = context.getMatrices();
        m.push();
        m.translate(centerX, y, 0.0f);
        m.scale(scale, scale, 1.0f);
        int tw = this.textRenderer.getWidth(text);
        context.drawText(this.textRenderer, text, -tw / 2, 0, color, shadow);
        m.pop();
    }
}
