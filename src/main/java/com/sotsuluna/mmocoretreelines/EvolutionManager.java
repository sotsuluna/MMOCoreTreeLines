package com.sotsuluna.mmocoretreelines;

import io.lumine.mythic.lib.api.player.EquipmentSlot;
import io.lumine.mythic.lib.api.player.MMOPlayerData;
import io.lumine.mythic.lib.api.stat.StatInstance;
import io.lumine.mythic.lib.api.stat.StatMap;
import io.lumine.mythic.lib.api.stat.modifier.StatModifier;
import io.lumine.mythic.lib.player.modifier.ModifierSource;
import io.lumine.mythic.lib.player.modifier.ModifierType;
import net.Indyuce.mmocore.MMOCore;
import net.Indyuce.mmocore.api.event.PlayerResourceUpdateEvent;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.api.player.profess.PlayerClass;
import net.Indyuce.mmocore.api.player.profess.SavedClassInformation;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Handles class evolution rights, MCGUI branch selection, variable stat inheritance,
 * login re-application, and emergency admin resets.
 */
public final class EvolutionManager {

    public static final int MIN_EVOLUTION_LEVEL = 30;
    public static final String MODIFIER_KEY = "evo_inherited";

    private static final List<String> CORE_INHERITED_STATS = List.of(
            "MAX_HEALTH",
            "ATTACK_DAMAGE",
            "ATTACK_SPEED",
            "MOVEMENT_SPEED",
            "MAX_STAMINA",
            "MAX_MANA"
    );

    public record BranchInfo(String id, String jpName, String role, String desc, String resourceLabel, String accent) {}

    private static final Map<String, List<String>> ORIGIN_TO_BRANCHES = Map.of(
            "GLADIATOR", List.of("HEAVY_KNIGHT", "SWORD_SAINT", "PALADIN"),
            "MARAUDER", List.of("BERSERKER", "JUGGERNAUT", "OVERLORD"),
            "PUGILIST", List.of("COMBO_FIGHTER", "MARTIAL_ARTIST", "KI_MASTER"),
            "LANCER", List.of("DRAGOON", "VALKYRIE", "HEAVY_LANCER"),
            "ARCHER", List.of("SNIPER", "RANGER", "BARD"),
            "THAUMATURGE", List.of("BLACK_MAGE", "CURSER", "SPELLBLADE"),
            "ARCANIST", List.of("SUMMONER", "SCHOLAR", "ALCHEMIST"),
            "CONJURER", List.of("HIGH_PRIEST", "DRUID", "ASTROLOGIAN")
    );

    private static final Map<String, BranchInfo> BRANCH_INFO = createBranchInfoMap();
    private static final Set<String> ALL_ADVANCED_CLASSES = Collections.unmodifiableSet(BRANCH_INFO.keySet());

    private final JavaPlugin plugin;
    private final NamespacedKey legacyRightKey;
    private final NamespacedKey rightsKey;
    private final NamespacedKey originClassKey;
    private final NamespacedKey originLevelKey;
    private final NamespacedKey advClassKey;

    public EvolutionManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.legacyRightKey = new NamespacedKey(plugin, "evo_right");
        this.rightsKey = new NamespacedKey(plugin, "evo_rights");
        this.originClassKey = new NamespacedKey(plugin, "evo_origin_class");
        this.originLevelKey = new NamespacedKey(plugin, "evo_origin_level");
        this.advClassKey = new NamespacedKey(plugin, "evo_adv_class");
    }

    private static Map<String, BranchInfo> createBranchInfoMap() {
        Map<String, BranchInfo> m = new LinkedHashMap<>();
        // gladiator
        m.put("HEAVY_KNIGHT", new BranchInfo("HEAVY_KNIGHT", "重盾騎士", "タンク", "巨大な盾と重鎧で味方を守り抜く鉄壁の守護者。", "スタミナ", "#5ea8ff"));
        m.put("SWORD_SAINT", new BranchInfo("SWORD_SAINT", "剣聖", "近接DPS", "極限まで研ぎ澄まされた剣技で敵を斬り伏せる達人。", "スタミナ", "#ff6b6b"));
        m.put("PALADIN", new BranchInfo("PALADIN", "聖騎士", "タンク / 支援", "聖なる加護と盾技で仲間を癒し守る光の騎士。", "スタミナ", "#ffd56b"));
        // marauder
        m.put("BERSERKER", new BranchInfo("BERSERKER", "狂戦士", "近接DPS", "理性を捨てた苛烈な連撃で戦場を蹂躙する斧の戦士。", "スタミナ", "#ff5268"));
        m.put("JUGGERNAUT", new BranchInfo("JUGGERNAUT", "重戦士", "タンク", "圧倒的な耐久力と一撃の重みで前線を支える巨漢。", "スタミナ", "#5ea8ff"));
        m.put("OVERLORD", new BranchInfo("OVERLORD", "覇王", "近接DPS / 統率", "覇気と剛腕で敵軍を粉砕し戦場を支配する王者。", "スタミナ", "#ffd56b"));
        // pugilist
        m.put("COMBO_FIGHTER", new BranchInfo("COMBO_FIGHTER", "連撃闘士", "近接DPS", "目にも留まらぬ拳撃を絶え間なく叩き込む連撃の極み。", "スタミナ", "#ff8c42"));
        m.put("MARTIAL_ARTIST", new BranchInfo("MARTIAL_ARTIST", "武闘家", "近接DPS", "鍛え抜いた体術と反撃技で強敵を打ち倒す求道者。", "スタミナ", "#ff5268"));
        m.put("KI_MASTER", new BranchInfo("KI_MASTER", "気功師", "近中距離DPS / 支援", "体内の気を練り上げ、気功波と治癒で戦う達人。", "スタミナ", "#5ee6ff"));
        // lancer
        m.put("DRAGOON", new BranchInfo("DRAGOON", "竜騎士", "近接DPS", "天高く跳躍し、竜の力を宿した槍で敵を貫く蒼の騎士。", "スタミナ", "#5ea8ff"));
        m.put("VALKYRIE", new BranchInfo("VALKYRIE", "戦乙女", "機動DPS / 支援", "戦場を疾駆し、華麗な槍捌きで味方を鼓舞する戦乙女。", "スタミナ", "#ffd56b"));
        m.put("HEAVY_LANCER", new BranchInfo("HEAVY_LANCER", "重槍兵", "タンク / 近接", "長槍と重装を兼ね備え、鉄壁の槍陣で敵を寄せ付けない。", "スタミナ", "#7be3ff"));
        // archer
        m.put("SNIPER", new BranchInfo("SNIPER", "狙撃手", "遠距離物理DPS", "超遠距離から急所を正確に撃ち抜く一撃必殺の射手。", "スタミナ", "#ff6b6b"));
        m.put("RANGER", new BranchInfo("RANGER", "遊撃手", "遠距離物理DPS", "高い機動力と罠・連射で戦場を翻弄する俊敏な狩人。", "スタミナ", "#55ff99"));
        m.put("BARD", new BranchInfo("BARD", "吟遊詩人", "遠距離支援", "戦歌と矢の雨で仲間の士気と能力を高める奏者。", "スタミナ", "#ffd56b"));
        // thaumaturge
        m.put("BLACK_MAGE", new BranchInfo("BLACK_MAGE", "黒魔導士", "魔法DPS", "破壊の魔法を極め、圧倒的な火力で敵を焼き尽くす。", "マナ (MP)", "#c77dff"));
        m.put("CURSER", new BranchInfo("CURSER", "呪詛師", "魔法DPS / デバフ", "深淵の呪詛で敵を蝕み、弱体化と継続ダメージを与える。", "マナ (MP)", "#ff5268"));
        m.put("SPELLBLADE", new BranchInfo("SPELLBLADE", "魔法剣士", "近接 / 魔法両立", "魔力を刃に纏わせ、剣と魔法の連撃を繰り出す戦士。", "マナ (MP)", "#5ee6ff"));
        // arcanist
        m.put("SUMMONER", new BranchInfo("SUMMONER", "召喚士", "魔法DPS", "異界の召喚獣を呼び出し、強大な魔力で戦う秘術師。", "マナ (MP)", "#c77dff"));
        m.put("SCHOLAR", new BranchInfo("SCHOLAR", "学者", "ヒーラー / 支援", "戦術眼と防護障壁でパーティの被害を抑える軍師。", "マナ (MP)", "#5ee6ff"));
        m.put("ALCHEMIST", new BranchInfo("ALCHEMIST", "錬金術師", "支援 / デバフ", "秘薬と錬成術を操り、回復と弱体を自在に行う研究者。", "マナ (MP)", "#55ff99"));
        // conjurer
        m.put("HIGH_PRIEST", new BranchInfo("HIGH_PRIEST", "大神官", "ヒーラー", "至高の聖魔法で仲間を癒し蘇らせる最高位の癒し手。", "マナ (MP)", "#ffd56b"));
        m.put("DRUID", new BranchInfo("DRUID", "自然術師", "ヒーラー / 魔法", "大地の恵みと自然の力で継続回復と攻防を担う術師。", "マナ (MP)", "#55ff99"));
        m.put("ASTROLOGIAN", new BranchInfo("ASTROLOGIAN", "占星術師", "ヒーラー / 支援", "星々の導きを読み解き、仲間へ強力な加護を授ける。", "マナ (MP)", "#7be3ff"));
        return Collections.unmodifiableMap(m);
    }

    public static boolean isInitialClass(String classId) {
        return classId != null && ORIGIN_TO_BRANCHES.containsKey(classId.toUpperCase(Locale.ROOT));
    }

    public static boolean isAdvancedClass(String classId) {
        return classId != null && ALL_ADVANCED_CLASSES.contains(classId.toUpperCase(Locale.ROOT));
    }

    public static Set<String> getAllAdvancedClassIds() {
        return ALL_ADVANCED_CLASSES;
    }

    public static String getAdvancedClassDisplayName(String classId) {
        if (classId == null) return "";
        BranchInfo info = BRANCH_INFO.get(classId.toUpperCase(Locale.ROOT));
        return info != null ? info.jpName() : classId.toUpperCase(Locale.ROOT);
    }

    public static List<String> getBranches(String originClassId) {
        if (originClassId == null) return List.of();
        return ORIGIN_TO_BRANCHES.getOrDefault(originClassId.toUpperCase(Locale.ROOT), List.of());
    }

    public Set<String> getEvolutionRights(Player player) {
        String raw = player.getPersistentDataContainer().get(rightsKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim().toUpperCase(Locale.ROOT);
            if (!trimmed.isEmpty() && ALL_ADVANCED_CLASSES.contains(trimmed)) {
                result.add(trimmed);
            }
        }
        return Collections.unmodifiableSet(result);
    }

    private void saveEvolutionRights(Player player, Set<String> rights) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.remove(legacyRightKey);
        if (rights == null || rights.isEmpty()) {
            pdc.remove(rightsKey);
            return;
        }
        pdc.set(rightsKey, PersistentDataType.STRING, String.join(",", rights));
    }

    public boolean hasEvolutionRight(Player player, String classId) {
        if (classId == null) return false;
        return getEvolutionRights(player).contains(classId.toUpperCase(Locale.ROOT));
    }

    public boolean hasAnyBranchRight(Player player, String originClassId) {
        Set<String> rights = getEvolutionRights(player);
        for (String branch : getBranches(originClassId)) {
            if (rights.contains(branch)) {
                return true;
            }
        }
        return false;
    }

    public void grantEvolutionRight(Player player, String classIdOrAll) {
        Set<String> rights = new LinkedHashSet<>(getEvolutionRights(player));
        if ("all".equalsIgnoreCase(classIdOrAll)) {
            rights.addAll(ALL_ADVANCED_CLASSES);
        } else if (isAdvancedClass(classIdOrAll)) {
            rights.add(classIdOrAll.toUpperCase(Locale.ROOT));
        }
        saveEvolutionRights(player, rights);
    }

    public void revokeEvolutionRight(Player player, String classIdOrAll) {
        revokeEvolutionRight(player, classIdOrAll, true);
    }

    public void revokeEvolutionRight(Player player, String classIdOrAll, boolean clearTrialOnEmpty) {
        if ("all".equalsIgnoreCase(classIdOrAll)) {
            saveEvolutionRights(player, Set.of());
            if (clearTrialOnEmpty) {
                clearBetonQuestTrialState(player);
            }
            return;
        }
        Set<String> rights = new LinkedHashSet<>(getEvolutionRights(player));
        if (classIdOrAll != null) {
            rights.remove(classIdOrAll.toUpperCase(Locale.ROOT));
        }
        saveEvolutionRights(player, rights);
        if (clearTrialOnEmpty && rights.isEmpty()) {
            clearBetonQuestTrialState(player);
        }
    }

    public void clearBetonQuestTrialState(Player player) {
        if (player == null || !Bukkit.getPluginManager().isPluginEnabled("BetonQuest")) {
            return;
        }
        Runnable task = () -> {
            String name = player.getName();
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "bq tags " + name + " del evolution_test.evo_trial_cleared");
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "bq tags " + name + " del evolution_test.evo_trial_started");
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "bq tags " + name + " del evolution_test.evo_trial_mob_done");
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "bq objectives " + name + " del evolution_test.kill_zombie_trial");
        };
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    public String getStoredOriginClass(Player player) {
        return player.getPersistentDataContainer().get(originClassKey, PersistentDataType.STRING);
    }

    public Integer getStoredOriginLevel(Player player) {
        return player.getPersistentDataContainer().get(originLevelKey, PersistentDataType.INTEGER);
    }

    public String getStoredAdvClass(Player player) {
        return player.getPersistentDataContainer().get(advClassKey, PersistentDataType.STRING);
    }

    /**
     * Computes target Lv.1 advanced-class base stats from origin class and level:
     * movement-speed = 1.0x, all other inherited stats = 1.5x.
     */
    public Map<String, Double> computeInheritedStats(PlayerClass originClass, int originLevel) {
        Map<String, Double> targets = new LinkedHashMap<>();
        Set<String> statsToProcess = new LinkedHashSet<>(CORE_INHERITED_STATS);
        for (String extra : originClass.getStats()) {
            if (!extra.equalsIgnoreCase("MAX_RAGE")
                    && MMOCore.plugin.statManager.getRegistered().contains(extra)) {
                statsToProcess.add(extra);
            }
        }

        for (String stat : statsToProcess) {
            double originVal;
            if (stat.equals("MAX_STAMINA")
                    && !originClass.getStats().contains("MAX_STAMINA")
                    && originClass.getStats().contains("MAX_RAGE")) {
                originVal = originClass.calculateBaseStat("MAX_RAGE", originLevel);
            } else {
                originVal = originClass.calculateBaseStat(stat, originLevel);
            }
            double mult = getStatMultiplier(stat);
            targets.put(stat, originVal * mult);
        }
        return targets;
    }

    private double getStatMultiplier(String stat) {
        org.bukkit.configuration.file.FileConfiguration cfg = plugin.getConfig();
        String upper = stat.toUpperCase(Locale.ROOT);
        if (cfg.contains("evolution.stat-multipliers." + upper)) {
            return cfg.getDouble("evolution.stat-multipliers." + upper, 1.5);
        }
        return cfg.getDouble("evolution.default-multiplier", upper.equals("MOVEMENT_SPEED") ? 1.0 : 1.5);
    }

    /**
     * Removes any prior evolution stat modifiers and applies the player's inherited
     * stat delta if they are currently on an advanced class with recorded PDC origin data.
     */
    public void applyEvolutionStats(Player player) {
        if (player == null || !player.isOnline()) return;
        MMOPlayerData mmoData = MMOPlayerData.getOrNull(player);
        if (mmoData == null) return;
        StatMap statMap = mmoData.getStatMap();

        // Always strip stale modifiers first
        for (String registeredStat : MMOCore.plugin.statManager.getRegistered()) {
            StatInstance inst = statMap.getInstance(registeredStat);
            inst.removeIf(key -> key.equals(MODIFIER_KEY));
        }

        if (!PlayerData.has(player)) return;
        PlayerData data = PlayerData.get(player);
        PlayerClass curClass = data.getProfess();
        if (curClass == null || !isAdvancedClass(curClass.getId())) {
            return;
        }

        String originId = getStoredOriginClass(player);
        Integer originLvl = getStoredOriginLevel(player);
        if (originId == null || originLvl == null || originLvl < 1) {
            return;
        }

        PlayerClass originClass = MMOCore.plugin.classManager.get(originId.toUpperCase(Locale.ROOT));
        if (originClass == null) {
            return;
        }

        Map<String, Double> targetStats = computeInheritedStats(originClass, originLvl);
        statMap.bufferUpdates(() -> {
            for (Map.Entry<String, Double> entry : targetStats.entrySet()) {
                String stat = entry.getKey();
                if (!MMOCore.plugin.statManager.getRegistered().contains(stat)) continue;
                double targetLv1 = entry.getValue();
                double advLv1 = curClass.calculateBaseStat(stat, 1);
                double delta = targetLv1 - advLv1;
                if (Math.abs(delta) > 1e-9) {
                    StatModifier mod = new StatModifier(
                            MODIFIER_KEY,
                            stat,
                            delta,
                            ModifierType.FLAT,
                            EquipmentSlot.OTHER,
                            ModifierSource.OTHER
                    );
                    statMap.getInstance(stat).registerModifier(mod);
                }
            }
        });
    }

    public void openEvolutionGui(Player player) {
        if (!PlayerData.has(player)) {
            player.sendMessage(Component.text("§cプレイヤーデータの読み込みが完了していません。"));
            return;
        }
        PlayerData data = PlayerData.get(player);
        PlayerClass curClass = data.getProfess();
        String curId = curClass.getId().toUpperCase(Locale.ROOT);
        String curName = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', curClass.getName()));

        if (isAdvancedClass(curId)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 1.0f);
            player.sendMessage(Component.text("§eすでに上位職「" + curName + "」に進化しています。"));
            return;
        }
        if (!isInitialClass(curId)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
            player.sendMessage(Component.text("§c上位職へ進化するには、まず初期クラスを選択してください。"));
            return;
        }
        int curLvl = data.getLevel();
        if (curLvl < MIN_EVOLUTION_LEVEL) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
            player.sendMessage(Component.text("§c上位職への進化にはクラスレベル " + MIN_EVOLUTION_LEVEL + " 以上が必要です。（現在 Lv." + curLvl + "）"));
            return;
        }

        List<String> branches = getBranches(curId);
        Set<String> rights = getEvolutionRights(player);
        Map<String, Double> preview = computeInheritedStats(curClass, curLvl);
        String html = buildEvolutionHtml(curName, curLvl, branches, rights, preview);
        String pageName = "evo_" + player.getUniqueId().toString().replace("-", "").substring(0, 8);

        try {
            File dir = new File("/opt/minecraft/plugins/MCGUI/pages");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, pageName + ".html");
            Files.writeString(out.toPath(), html, StandardCharsets.UTF_8);

            Bukkit.getScheduler().runTask(plugin, () -> {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "mcgui reload " + pageName);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "mcgui open " + pageName + " " + player.getName());
            });
        } catch (Exception e) {
            player.sendMessage(Component.text("§c進化画面の生成に失敗しました: " + e.getMessage()));
        }
    }

    public void executeEvolution(Player player, String targetClassArg) {
        if (!PlayerData.has(player)) {
            player.sendMessage(Component.text("§cプレイヤーデータが見つかりません。"));
            return;
        }
        PlayerData data = PlayerData.get(player);
        PlayerClass originClass = data.getProfess();
        String originId = originClass.getId().toUpperCase(Locale.ROOT);
        String targetId = targetClassArg.toUpperCase(Locale.ROOT);

        if (isAdvancedClass(originId)) {
            player.sendMessage(Component.text("§cすでに上位職へ進化済みです。"));
            return;
        }
        if (!isInitialClass(originId)) {
            player.sendMessage(Component.text("§c現在のクラスからは進化できません。"));
            return;
        }
        int originLvl = data.getLevel();
        if (originLvl < MIN_EVOLUTION_LEVEL) {
            player.sendMessage(Component.text("§c進化にはクラスレベル " + MIN_EVOLUTION_LEVEL + " 以上が必要です。"));
            return;
        }
        if (!getBranches(originId).contains(targetId)) {
            player.sendMessage(Component.text("§c「" + targetId + "」は現在のクラスからの進化先ではありません。"));
            return;
        }
        if (!hasEvolutionRight(player, targetId)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
            player.sendMessage(Component.text("§c「" + getAdvancedClassDisplayName(targetId) + "」の進化権を持っていません。"));
            return;
        }

        PlayerClass targetClass = MMOCore.plugin.classManager.get(targetId);
        if (targetClass == null) {
            player.sendMessage(Component.text("§c上位職データ（" + targetId + "）が読み込まれていません。"));
            return;
        }

        // Persist evolution origin metadata and consume the used right
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.set(originClassKey, PersistentDataType.STRING, originId);
        pdc.set(originLevelKey, PersistentDataType.INTEGER, originLvl);
        pdc.set(advClassKey, PersistentDataType.STRING, targetId);
        revokeEvolutionRight(player, targetId, false);

        // Switch class via SavedClassInformation starting at Lv.1
        SavedClassInformation freshInfo = new SavedClassInformation(MMOCore.plugin.playerDataManager.getDefaultData());
        freshInfo.load(targetClass, data);
        if (data.getLevel() != 1) {
            data.setLevel(1);
        }

        // Apply inherited stat modifiers
        applyEvolutionStats(player);

        // Refill resources after stat update
        double maxMana = data.getStats().getStat("MAX_MANA");
        double maxStamina = data.getStats().getStat("MAX_STAMINA");
        data.setMana(maxMana, PlayerResourceUpdateEvent.UpdateReason.CHOOSE_CLASS);
        data.setStamina(maxStamina, PlayerResourceUpdateEvent.UpdateReason.CHOOSE_CLASS);
        data.heal(9999.0, PlayerResourceUpdateEvent.UpdateReason.CHOOSE_CLASS);

        String originJp = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', originClass.getName()));
        String targetJp = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', targetClass.getName()));

        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        player.sendMessage(Component.text("§6§l========================================"));
        player.sendMessage(Component.text("§e§l  上位職への進化完了！"));
        player.sendMessage(Component.text("§f  " + originJp + " (Lv." + originLvl + ") §7→ §b§l" + targetJp + " (Lv.1)"));
        player.sendMessage(Component.text("§7  移動速度 1.0倍 / その他基礎ステータス 1.5倍を引き継ぎました。"));
        player.sendMessage(Component.text("§6§l========================================"));
    }

    public void resetEvolution(CommandSender sender, Player target, String overrideClassArg, Integer overrideLevelArg) {
        if (!PlayerData.has(target)) {
            sender.sendMessage(Component.text("§cプレイヤーデータが見つかりません: " + target.getName()));
            return;
        }
        PlayerData data = PlayerData.get(target);
        String storedOrigin = getStoredOriginClass(target);
        Integer storedLevel = getStoredOriginLevel(target);

        PersistentDataContainer pdc = target.getPersistentDataContainer();
        pdc.remove(legacyRightKey);
        pdc.remove(rightsKey);
        pdc.remove(originClassKey);
        pdc.remove(originLevelKey);
        pdc.remove(advClassKey);
        clearBetonQuestTrialState(target);

        PlayerClass resetClass = null;
        if (overrideClassArg != null && !overrideClassArg.isEmpty()) {
            resetClass = MMOCore.plugin.classManager.get(overrideClassArg.toUpperCase(Locale.ROOT));
            if (resetClass == null) {
                sender.sendMessage(Component.text("§c指定されたクラスが見つかりません: " + overrideClassArg));
                return;
            }
        } else if (storedOrigin != null) {
            resetClass = MMOCore.plugin.classManager.get(storedOrigin.toUpperCase(Locale.ROOT));
        }
        if (resetClass == null) {
            resetClass = MMOCore.plugin.classManager.getDefaultClass();
        }

        boolean restoredSaved = false;
        if (overrideClassArg == null && overrideLevelArg == null && data.getClassInfo(resetClass) != null) {
            data.getClassInfo(resetClass).load(resetClass, data);
            restoredSaved = true;
        } else {
            SavedClassInformation freshInfo = new SavedClassInformation(MMOCore.plugin.playerDataManager.getDefaultData());
            freshInfo.load(resetClass, data);
            int targetLv = overrideLevelArg != null ? Math.max(1, overrideLevelArg)
                    : (storedLevel != null ? Math.max(1, storedLevel) : 1);
            data.setLevel(targetLv);
        }

        // Strip inherited modifiers and update base class stats
        applyEvolutionStats(target);
        data.getStats().updateStats();

        String resetName = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', resetClass.getName()));
        sender.sendMessage(Component.text("§a[EvoReset] " + target.getName() + " を " + resetName
                + " (Lv." + data.getLevel() + ") にリセットしました。"
                + (restoredSaved ? "（保存済みクラスデータを復元）" : "")));
        target.sendMessage(Component.text("§e管理者によってクラス進化状態がリセットされました（現在: " + resetName + " Lv." + data.getLevel() + "）。"));
    }

    private String buildEvolutionHtml(String originName, int originLevel, List<String> branchIds,
                                      Set<String> rights, Map<String, Double> stats) {
        String hp = formatStat(stats.getOrDefault("MAX_HEALTH", 20.0));
        String atk = formatStat(stats.getOrDefault("ATTACK_DAMAGE", 2.0));
        String aspd = formatStat(stats.getOrDefault("ATTACK_SPEED", 4.0));
        String spd = formatStat(stats.getOrDefault("MOVEMENT_SPEED", 0.1), 3);

        int unlockedCount = 0;
        StringBuilder cards = new StringBuilder();
        for (String id : branchIds) {
            BranchInfo info = BRANCH_INFO.get(id);
            if (info == null) continue;
            if (!rights.contains(id)) continue;
            unlockedCount++;
            boolean isMana = info.resourceLabel().contains("MP");
            String resLabel = isMana ? "最大マナ (MP)" : "最大スタミナ";
            String resVal = formatStat(stats.getOrDefault(isMana ? "MAX_MANA" : "MAX_STAMINA", 20.0));
            cards.append("<div class=\"card\" style=\"--accent: ")
                    .append(info.accent()).append(";\">")
                    .append("<div class=\"c-top\">")
                    .append("<span class=\"c-role\">").append(escHtml(info.role())).append("</span>")
                    .append("<span class=\"c-status unlocked\">✓ 進化可能</span>")
                    .append("</div>")
                    .append("<div class=\"c-name\">").append(escHtml(info.jpName())).append("</div>")
                    .append("<div class=\"c-desc\">").append(escHtml(info.desc())).append("</div>")
                    .append("<div class=\"c-stats\">")
                    .append("<div class=\"st\"><span>最大HP (1.5x)</span><b>").append(hp).append("</b></div>")
                    .append("<div class=\"st\"><span>攻撃力 (1.5x)</span><b>").append(atk).append("</b></div>")
                    .append("<div class=\"st\"><span>攻撃速度 (1.5x)</span><b>").append(aspd).append("</b></div>")
                    .append("<div class=\"st\"><span>移動速度 (1.0x)</span><b>").append(spd).append("</b></div>")
                    .append("<div class=\"st\"><span>").append(resLabel).append(" (1.5x)</span><b>").append(resVal).append("</b></div>")
                    .append("</div>")
                    .append("<a class=\"btn-evo\" data-command=\"evoexec ").append(info.id())
                    .append("\" data-close>この上位職に進化する</a>")
                    .append("</div>");
        }

        if (unlockedCount == 0) {
            cards.append("<div class=\"empty-state\">")
                    .append("<div class=\"empty-title\">進化可能な上位職がまだ解放されていません</div>")
                    .append("<div class=\"empty-desc\">「進化の試練官」から試練を受け、上位職への進化権を獲得してください。</div>")
                    .append("</div>");
        }

        String noticeText = unlockedCount == 0
                ? "※ 進化権を獲得すると、ここに進化可能な上位職が表示されます。"
                : "※ 一度上位職へ進化すると通常の /class によるやり直しはできません（最大Lv.1000）。進化時に使用した進化権は消費されます。";

        return """
<!doctype html>
<html lang="ja">
<head>
<meta charset="utf-8">
<title>上位職進化</title>
<meta name="ui:overlay" content="none">
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  html, body {
    height: 100%; overflow: hidden;
    font-family: Minecraft, "DotGothic16", monospace;
    background: transparent;
    color: #eef2ff;
    display: flex; align-items: center; justify-content: center;
  }
  .panel {
    width: 920px;
    background: rgba(18, 23, 36, 0.96);
    border: 3px solid #0d1018;
    box-shadow: 0 0 0 2px #425f85, 0 20px 50px rgba(0,0,0,0.8);
    border-radius: 6px;
    padding: 18px 20px;
    display: flex; flex-direction: column; gap: 14px;
  }
  .header {
    display: flex; justify-content: space-between; align-items: center;
    border-bottom: 2px solid #2b3e59; padding-bottom: 10px;
  }
  .header h1 { font-size: 22px; color: #ffd56b; font-weight: 400; }
  .badge-group { display: flex; gap: 8px; align-items: center; }
  .badge {
    font-size: 13px; color: #7be3ff;
    background: #131c2e; border: 1px solid #355278;
    padding: 5px 10px; border-radius: 4px;
  }
  .badge-unlock {
    font-size: 13px; color: #ffd56b;
    background: #1a2130; border: 1px solid #6b5626;
    padding: 5px 10px; border-radius: 4px;
  }
  .notice {
    font-size: 13px; color: #b8c7eb;
    background: #131826; border-left: 3px solid #ffd56b;
    padding: 7px 12px;
  }
  .cards { display: flex; gap: 12px; justify-content: center; }
  .card {
    flex: 1;
    max-width: 300px;
    background: #131826;
    border: 2px solid #2e3c5c;
    border-top: 4px solid var(--accent, #7be3ff);
    border-radius: 5px;
    padding: 14px;
    display: flex; flex-direction: column; gap: 8px;
  }
  .empty-state {
    width: 100%;
    background: #131826;
    border: 2px dashed #35476b;
    border-radius: 6px;
    padding: 42px 24px;
    text-align: center;
    display: flex; flex-direction: column; gap: 10px;
  }
  .empty-title { font-size: 18px; color: #ffd56b; }
  .empty-desc { font-size: 13px; color: #b8c7eb; }
  .card.locked {
    background: #0f131d;
    border-color: #202738;
    border-top-color: #3d4659;
    opacity: 0.72;
  }
  .c-top { display: flex; justify-content: space-between; align-items: center; gap: 6px; }
  .c-role { font-size: 12px; color: var(--accent, #7be3ff); }
  .card.locked .c-role { color: #7a869f; }
  .c-status {
    font-size: 11px; padding: 2px 7px; border-radius: 3px;
  }
  .c-status.unlocked {
    color: #7bffb8; background: #133124; border: 1px solid #2b6e4e;
  }
  .c-status.locked {
    color: #9aa4b8; background: #191e2b; border: 1px solid #353e52;
  }
  .c-name { font-size: 20px; color: #ffffff; }
  .card.locked .c-name { color: #9ea8bd; }
  .c-desc { font-size: 13px; color: #c7d4f0; line-height: 1.45; min-height: 40px; }
  .card.locked .c-desc { color: #7f8ca8; }
  .c-stats {
    background: #0e121c; border: 1px solid #25314a; border-radius: 4px;
    padding: 8px 10px; display: flex; flex-direction: column; gap: 4px;
    margin: 4px 0;
  }
  .st { display: flex; justify-content: space-between; font-size: 13px; color: #9db0d8; }
  .st b { color: #eef2ff; font-weight: 400; }
  .btn-evo {
    display: block; text-align: center; text-decoration: none;
    background: #237a52; border: 2px solid #12422b; border-radius: 4px;
    color: #fff; font-size: 14px; padding: 9px 10px; cursor: pointer;
    margin-top: auto;
  }
  .btn-evo:hover { background: #2ca06b; border-color: #7be3ff; }
  .btn-locked {
    display: block; text-align: center;
    background: #1a1f2b; border: 2px solid #2a3245; border-radius: 4px;
    color: #828ca3; font-size: 13px; padding: 9px 10px;
    margin-top: auto;
  }
  .footer { display: flex; justify-content: flex-end; }
  .btn-close {
    background: #9e2a3b; border: 2px solid #4d131b; border-radius: 4px;
    color: #fff; font-size: 14px; padding: 7px 24px; text-decoration: none; cursor: pointer;
  }
  .btn-close:hover { background: #c4374b; }
</style>
</head>
<body>
<div class="panel">
  <div class="header">
    <h1>上位職への進化（__ORIGIN_NAME__ Lv.__ORIGIN_LVL__）</h1>
    <div class="badge-group">
      <div class="badge-unlock">解放済み: __UNLOCKED_CNT__ / __TOTAL_CNT__ 職</div>
      <div class="badge">移動速度 1.0倍 / その他基礎ステ 1.5倍引継ぎ</div>
    </div>
  </div>
  <div class="notice">__NOTICE__</div>
  <div class="cards">__CARDS__</div>
  <div class="footer">
    <a class="btn-close" data-action="close" data-key="q">閉じる</a>
  </div>
</div>
</body>
</html>
"""
                .replace("__ORIGIN_NAME__", escHtml(originName))
                .replace("__ORIGIN_LVL__", String.valueOf(originLevel))
                .replace("__UNLOCKED_CNT__", String.valueOf(unlockedCount))
                .replace("__TOTAL_CNT__", String.valueOf(branchIds.size()))
                .replace("__NOTICE__", escHtml(noticeText))
                .replace("__CARDS__", cards.toString());
    }

    private static String formatStat(double val) {
        return formatStat(val, 2);
    }

    private static String formatStat(double val, int decimals) {
        String fmt = String.format(Locale.US, "%." + decimals + "f", val);
        if (fmt.contains(".")) {
            fmt = fmt.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return fmt;
    }

    private static String escHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
