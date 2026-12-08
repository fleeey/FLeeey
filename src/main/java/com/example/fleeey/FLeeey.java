
package com.example.fleeey;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Fleeey implements ClientModInitializer {

    private static boolean autoParkour = false;
    private static boolean autoMath = false;
    private static boolean aiEnabled = true;

    private static PendingPunishment pendingPunishment = null;
    private static KeyBinding quickKissKey;

    private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor();
    private static final Pattern MATH_PATTERN = Pattern.compile("(\\d+)\\s*([+\\-*/x:])\\s*(\\d+)");
    private static final Pattern CHAT_MSG_PATTERN = Pattern.compile("(?:\\[.*?\\]\\s*)*([A-Za-z0-9_]{3,16})\\s*(?:»|:|->|>)\\s*(.+)");
    private static final Pattern PUNISH_LOG_PATTERN = Pattern.compile("([A-Za-z0-9_]{3,16})\\s+(замутил|забанил|кикнул|предупредил)\\s+([A-Za-z0-9_]{3,16}).*?(?:причина|за)\\s*:?\\s*(.+)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern UNPUNISH_LOG_PATTERN = Pattern.compile("([A-Za-z0-9_]{3,16})\\s+(размутил|разбанил)\\s+([A-Za-z0-9_]{3,16})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    public record RulePunishment(String code, String shortLabel, String cmdTemplate) {}
    public record PendingPunishment(String target, String ruleCode, String shortLabel, String readyCommand) {}

    private static final Map<String, String> EMOTES = new LinkedHashMap<>();
    static {
        EMOTES.put("k", "kiss");
        EMOTES.put("h", "hug");
        EMOTES.put("sp", "spit");
        EMOTES.put("sl", "slap");
    }

    public static final Map<String, RulePunishment> SURVIVAL_RULES = new LinkedHashMap<>();
    static {
        SURVIVAL_RULES.put("4.1", new RulePunishment(
            "4.1",
            "Затрагивание семьи / оскорбление родных / розжиг (Мут 24ч)",
            "mute %player% 24h 4.1 Затрагивание семьи в оскорбительной форме / оскорбление родных и розжиг межнациональной розни"
        ));
        SURVIVAL_RULES.put("4.2", new RulePunishment(
            "4.2",
            "Гриферство, обман игроков, ловушки (Бан 12ч)",
            "ban %player% 12h 4.2 Гриферство, обман игроков при обмене или заманивание в ловушки"
        ));
        SURVIVAL_RULES.put("4.3", new RulePunishment(
            "4.3",
            "Подстрекательство к нарушению правил (Мут 30м)",
            "mute %player% 30m 4.3 Подстрекательство игроков к нарушению правил сервера"
        ));
        SURVIVAL_RULES.put("4.4", new RulePunishment(
            "4.4",
            "Неприличные постройки / символика (Бан 2д)",
            "ban %player% 2d 4.4 Строительство неприличных построек и запрещенной символики"

⟡ | 𝚏ʟ𝑒𝑒𝑒𝐲 ☕︎:
));
        SURVIVAL_RULES.put("4.5", new RulePunishment(
            "4.5",
            "Ссылки и реклама сторонних ресурсов (Мут 2ч)",
            "mute %player% 2h 4.5 Распространение сторонних ссылок и реклама посторонних ресурсов"
        ));
        SURVIVAL_RULES.put("4.6", new RulePunishment(
            "4.6",
            "Оскорбление игроков / Капс в чате (Мут 30м)",
            "mute %player% 30m 4.6 Оскорбление игроков в чате или злоупотребление капсом (CAPS)"
        ));
        SURVIVAL_RULES.put("4.8", new RulePunishment(
            "4.8",
            "Помеха игровому процессу и комфортной игре (Бан 1ч)",
            "ban %player% 1h 4.8 Создание помех комфортной игре и препятствование игровому процессу"
        ));
        SURVIVAL_RULES.put("4.9w", new RulePunishment(
            "4.9",
            "Необоснованное наказание (Варн на первый раз)",
            "warn %player% 4.9 Необоснованная выдача наказания игроку без весомой причины и доказательств"
        ));
        SURVIVAL_RULES.put("4.9m", new RulePunishment(
            "4.9",
            "Необоснованный мут / варн / кик (Бан 1ч)",
            "ban %player% 1h 4.9 Необоснованное наказание игроков (выдача мута, варна или кика без причины)"
        ));
        SURVIVAL_RULES.put("4.9b", new RulePunishment(
            "4.9",
            "Необоснованный бан игрока (Бан 8ч)",
            "ban %player% 8h 4.9 Необоснованное наказание игроков (выдача бана без весомой причины)"
        ));
        SURVIVAL_RULES.put("4.10", new RulePunishment(
            "4.10",
            "Попрошайничество у администрации (Мут 1ч)",
            "mute %player% 1h 4.10 Навязчивое попрошайничество ресурсов, валюты или привилегий у администрации"
        ));
        SURVIVAL_RULES.put("4.11", new RulePunishment(
            "4.11",
            "Снятие чужого наказания без доказательств (Бан 3ч)",
            "ban %player% 3h 4.11 Необоснованное снятие наказания с игрока, выданного другим лицом"
        ));
        SURVIVAL_RULES.put("4.12", new RulePunishment(
            "4.12",
            "Использование багов и уязвимостей сервера (Бан 7д)",
            "ban %player% 7d 4.12 Использование багов, ошибок и уязвимостей игрового режима"
        ));
        SURVIVAL_RULES.put("4.13", new RulePunishment(
            "4.13",
            "Намеренное введение игроков в заблуждение (Мут 1ч)",
            "mute %player% 1h 4.13 Намеренный обман и введение игроков в заблуждение относительно механик и правил"
        ));
        SURVIVAL_RULES.put("4.14", new RulePunishment(
            "4.14",
            "Использование читов и стороннего ПО (Бан 30д)",
            "ban %player% 30d 4.14 Использование читов и запрещенных модификаций, дающих преимущество"
        ));
        SURVIVAL_RULES.put("4.15", new RulePunishment(
            "4.15",
            "Использование донат-возможностей в PvP (Бан 6ч)",
            "ban %player% 6h 4.15 Использование привилегий (/fly, /god, /vanish, /heal) во время PvP-сражения"
        ));
        SURVIVAL_RULES.put("4.17", new RulePunishment(
            "4.17",
            "Намеренное создание лагов и нагрузки (Бан 3д)",
            "ban %player% 3d 4.17 Создание лаг-машин и намеренная нагрузка на сервер"
        ));
        SURVIVAL_RULES.put("4.20", new RulePunishment(
            "4.20",
            "Выдача себя за администрацию проекта (Бан 3д)",
            "ban %player% 3d 4.20 Выдача себя за администрацию или персонал проекта MineBlaze"
        ));
    }

    @Override
    public void onInitializeClient() {
        registerKeybinds();
        registerCommands();
        registerChatListener();
        registerTickListener();
    }

    private void registerKeybinds() {
        quickKissKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.fleeey.kiss",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "category.fleeey"
        ));
    }

⟡ | 𝚏ʟ𝑒𝑒𝑒𝐲 ☕︎:
private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            EMOTES.forEach((shortCmd, serverCmd) -> {
                dispatcher.register(ClientCommandManager.literal(shortCmd)
                    .executes(ctx -> {
                        executeEmote(MinecraftClient.getInstance(), serverCmd);
                        return 1;
                    })
                );
            });

            dispatcher.register(ClientCommandManager.literal("ap")
                .executes(ctx -> {
                    autoParkour = !autoParkour;
                    MinecraftClient client = MinecraftClient.getInstance();
                    if (client.player != null) {
                        if (!autoParkour) client.options.forwardKey.setPressed(false);
                        client.player.sendMessage(Text.literal("§6[AutoParkour] " + (autoParkour ? "§aВКЛ" : "§cВЫКЛ")), true);
                    }
                    return 1;
                })
            );

            dispatcher.register(ClientCommandManager.literal("am")
                .executes(ctx -> {
                    autoMath = !autoMath;
                    MinecraftClient client = MinecraftClient.getInstance();
                    if (client.player != null) {
                        client.player.sendMessage(Text.literal("§6[AutoMath] " + (autoMath ? "§aВКЛ" : "§cВЫКЛ")), true);
                    }
                    return 1;
                })
            );

            dispatcher.register(ClientCommandManager.literal("ai")
                .executes(ctx -> {
                    aiEnabled = !aiEnabled;
                    MinecraftClient client = MinecraftClient.getInstance();
                    if (client.player != null) {
                        client.player.sendMessage(Text.literal("§6[AI-Выживание] " + (aiEnabled ? "§aВКЛ" : "§cВЫКЛ")), false);
                    }
                    return 1;
                })
                .then(ClientCommandManager.literal("accept")
                    .executes(ctx -> {
                        MinecraftClient client = MinecraftClient.getInstance();