package com.sotsuluna.mmocoretreelines;

import net.Indyuce.mmocore.MMOCore;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.gui.skilltree.NodeIncrementResult;
import net.Indyuce.mmocore.skilltree.NodeState;
import net.Indyuce.mmocore.skilltree.SkillTreeNode;
import net.Indyuce.mmocore.skilltree.tree.SkillTree;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class SkillTreeMcguiHelper {

    public static void openFor(JavaPlugin plugin, Player player, String selectedNodeId) {
        openFor(plugin, player, selectedNodeId, "", "");
    }

    public static void openFor(JavaPlugin plugin, Player player, String selectedNodeId, String panXArg, String panYArg) {
        PlayerData data = PlayerData.get(player);
        String classId = data.getProfess().getId().toLowerCase();
        String className = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', data.getProfess().getName()));

        if (!MMOCore.plugin.skillTreeManager.has(classId)) {
            player.sendMessage(net.kyori.adventure.text.Component.text("§e現在の職業のスキルツリーはまだ実装されていません。"));
            return;
        }
        SkillTree tree = MMOCore.plugin.skillTreeManager.get(classId);
        if (tree == null && data.getProfess() != null && !data.getProfess().getSkillTrees().isEmpty()) {
            tree = data.getProfess().getSkillTrees().get(0);
        }
        if (tree == null) {
            for (SkillTree t : MMOCore.plugin.skillTreeManager.getAll()) {
                tree = t;
                break;
            }
        }
        if (tree == null) {
            player.sendMessage(Component.text("§cこのクラスのスキルツリーが見つかりません。"));
            return;
        }

        File treeFile = new File("/opt/minecraft/plugins/MMOCore/skill-trees/" + tree.getId() + ".yml");
        YamlConfiguration treeCfg = treeFile.exists() ? YamlConfiguration.loadConfiguration(treeFile) : null;

        int treePts = data.getSkillTreePoints(tree.getId());
        int globalPts = data.getSkillTreePoints("global");
        int totalPts = treePts + globalPts;
        int reallocPts = data.getSkillTreeReallocationPoints();

        String selName = "ノードを選択";
        String selLvlText = "";
        String selLoreText = "左のスキルツリーからノードをクリックしてください。";

        StringBuilder nodesJson = new StringBuilder("[");
        List<SkillTreeNode> nodes = new ArrayList<>(tree.getNodes());
        String effectiveSelId = selectedNodeId;
        if ((effectiveSelId == null || effectiveSelId.isEmpty()) && !nodes.isEmpty()) {
            effectiveSelId = nodes.get(0).getId();
        }

        // Normalize spacing so both 1-step (other classes) and 2-step (gladiator) trees render at 76px per node
        int minStep = 2;
        for (int i = 0; i < nodes.size(); i++) {
            for (int j = i + 1; j < nodes.size(); j++) {
                int dx = Math.abs(nodes.get(i).getCoordinates().getX() - nodes.get(j).getCoordinates().getX());
                int dy = Math.abs(nodes.get(i).getCoordinates().getY() - nodes.get(j).getCoordinates().getY());
                if (dx == 1 || dy == 1) {
                    minStep = 1;
                    break;
                }
            }
            if (minStep == 1) break;
        }
        int stepPx = (minStep == 1) ? 76 : 38;

        for (int i = 0; i < nodes.size(); i++) {
            SkillTreeNode n = nodes.get(i);
            int lvl = data.getNodeLevel(n);
            int maxLvl = n.getMaxLevel();
            NodeState state = data.getNodeState(n);
            String name = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', n.getName()));

            StringBuilder lb = new StringBuilder();
            StringBuilder lbHtml = new StringBuilder();
            if (treeCfg != null) {
                List<String> cfgLore = treeCfg.getStringList("nodes." + n.getId() + ".lores." + lvl);
                if (cfgLore.isEmpty()) {
                    cfgLore = treeCfg.getStringList("nodes." + n.getId() + ".lores.0");
                }
                for (String l : cfgLore) {
                    String clean = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', l));
                    if (lb.length() > 0) { lb.append("\\n"); lbHtml.append("<br>"); }
                    lb.append(esc(clean));
                    lbHtml.append(clean.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
                }
            }
            if (lb.length() == 0) {
                try {
                    List<String> lines = n.getLore(data);
                    if (lines != null) {
                        for (String l : lines) {
                            String clean = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', l));
                            if (lb.length() > 0) { lb.append("\\n"); lbHtml.append("<br>"); }
                            lb.append(esc(clean));
                            lbHtml.append(clean.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
                        }
                    }
                } catch (Exception ignored) {}
            }

            if (n.getId().equals(effectiveSelId)) {
                selName = name;
                int cost = Math.max(1, n.getPointConsumption());
                selLvlText = "レベル: " + lvl + " / " + maxLvl + "  (消費ポイント: " + cost + ")";
                selLoreText = lbHtml.length() > 0 ? lbHtml.toString() : "説明はありません。";
            }

            int x = n.getCoordinates().getX();
            int y = n.getCoordinates().getY();
            String icon = detectIcon(name + " " + lb);
            boolean isRoot = false;

            if (i > 0) nodesJson.append(",");
            nodesJson.append(String.format(
                    "{\"id\":\"%s\",\"name\":\"%s\",\"x\":%d,\"y\":%d,\"lvl\":%d,\"max\":%d,\"state\":\"%s\",\"icon\":\"%s\",\"root\":%b}",
                    esc(n.getId()), esc(name), x, y, lvl, maxLvl, state.name(), icon, isRoot
            ));
        }
        nodesJson.append("]");

        String pageName = "st_" + player.getUniqueId().toString().replace("-", "").substring(0, 8);
        String html = buildHtml(className, tree.getId(), totalPts, reallocPts, nodesJson.toString(), effectiveSelId, selName, selLvlText, selLoreText, panXArg, panYArg, stepPx);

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
            player.sendMessage(Component.text("§cスキルツリーUIの生成に失敗しました: " + e.getMessage()));
        }
    }

    private static String detectIcon(String text) {
        if (text.contains("HP") || text.contains("体力") || text.contains("回復")) return "heart";
        if (text.contains("攻撃") || text.contains("剣") || text.contains("物理") || text.contains("ダメ")) return "sword";
        if (text.contains("耐性") || text.contains("防御") || text.contains("堅守") || text.contains("盾")) return "shield";
        if (text.contains("魔法") || text.contains("MP")) return "magic";
        if (text.contains("速度") || text.contains("クールダウン") || text.contains("クリティカル")) return "bolt";
        return "star";
    }

    public static void upgradeNode(JavaPlugin plugin, Player player, String treeId, String nodeId) {
        PlayerData data = PlayerData.get(player);
        SkillTree tree = MMOCore.plugin.skillTreeManager.get(treeId);
        if (tree == null) return;
        SkillTreeNode node = tree.getNode(nodeId);
        if (node == null) return;

        File treeFile = new File("/opt/minecraft/plugins/MMOCore/skill-trees/" + treeId + ".yml");
        if (treeFile.exists()) {
            YamlConfiguration treeCfg = YamlConfiguration.loadConfiguration(treeFile);
            for (String parentId : treeCfg.getStringList("nodes." + nodeId + ".parents")) {
                SkillTreeNode parentNode = tree.getNode(parentId);
                if (parentNode != null && data.getNodeLevel(parentNode) <= 0) {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    player.sendMessage(Component.text("§c前提ノード（" + ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', parentNode.getName())) + "）が未解放のため強化できません。"));
                    return;
                }
            }
        }

        if (data.getNodeLevel(node) >= node.getMaxLevel()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 1.0f);
            player.sendMessage(Component.text("§eこのノードはすでに最大レベルです！"));
            return;
        }

        NodeIncrementResult res = data.canIncrementNodeLevel(node);
        if (res == NodeIncrementResult.SUCCESS) {
            int cost = Math.max(1, node.getPointConsumption());
            int treePts = data.getSkillTreePoints(treeId);
            int useTree = Math.min(treePts, cost);
            if (useTree > 0) data.giveSkillTreePoints(treeId, -useTree);
            int rem = cost - useTree;
            if (rem > 0) data.giveSkillTreePoints("global", -rem);
            data.addNodeLevels(node, 1);
            int newLvl = data.getNodeLevel(node);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
            player.sendMessage(Component.text("§a「" + ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', node.getName())) + "」がレベル" + newLvl + "に強化されました！"));
            openFor(plugin, player, nodeId);
        } else {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
            player.sendMessage(Component.text("§cポイント不足または前提条件未達成のため強化できません。"));
        }
    }

    public static void reallocate(JavaPlugin plugin, Player player) {
        PlayerData data = PlayerData.get(player);
        int before = data.getSkillTreeReallocationPoints();
        if (before <= 0) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
            player.sendMessage(Component.text("§c再分配ポイントが不足しています。"));
            return;
        }
        String classId = data.getProfess().getId().toLowerCase();
        if (!MMOCore.plugin.skillTreeManager.has(classId)) {
            player.sendMessage(net.kyori.adventure.text.Component.text("§e現在の職業のスキルツリーはまだ実装されていません。"));
            return;
        }
        SkillTree tree = MMOCore.plugin.skillTreeManager.get(classId);
        int curTreePts = tree != null ? data.getSkillTreePoints(tree.getId()) : 0;
        int curGlobalPts = data.getSkillTreePoints("global");
        int spent = 0;
        if (tree != null) {
            for (SkillTreeNode n : tree.getNodes()) {
                int lvl = data.getNodeLevel(n);
                if (lvl > 0) {
                    spent += lvl * Math.max(1, n.getPointConsumption());
                }
            }
        }
        data.clearSkillTrees();
        if (tree != null) {
            data.setSkillTreePoints(tree.getId(), curTreePts + spent);
        }
        data.setSkillTreePoints("global", curGlobalPts);
        data.setSkillTreeReallocationPoints(Math.max(0, before - 1));
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.2f);
        player.sendMessage(Component.text("§eスキルツリーを再分配しました！"));
        openFor(plugin, player, "");
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    private static String buildHtml(String className, String treeId, int pts, int reallocPts, String nodesJson, String selId,
                                    String selName, String selLvl, String selLore, String panXArg, String panYArg, int stepPx) {
        String initPanX = (panXArg != null && !panXArg.isEmpty()) ? panXArg : "300";
        String initPanY = (panYArg != null && !panYArg.isEmpty()) ? panYArg : "115";
        String tpl = """
<!doctype html>
<html lang="ja">
<head>
<meta charset="utf-8">
<title>スキルツリー</title>
<meta name="ui:overlay" content="none">
<meta name="ui:fps" content="20">
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  html, body {
    height: 100%; overflow: hidden;
    font-family: Minecraft, "DotGothic16", monospace;
    background: transparent;
    color: #eef2ff;
    display: flex; align-items: center; justify-content: center;
  }
  .shell {
    width: 920px;
    display: flex; gap: 12px; align-items: stretch;
  }
  .left-panel {
    flex: 1;
    background: rgba(20, 26, 40, 0.95);
    border: 3px solid #0d1018;
    box-shadow: 0 0 0 2px #3a5678, 0 18px 45px rgba(0,0,0,0.75);
    border-radius: 6px;
    padding: 14px 16px;
    display: flex; flex-direction: column; gap: 10px;
  }
  .header {
    display: flex; justify-content: space-between; align-items: center;
    border-bottom: 2px solid #2b3e59; padding-bottom: 8px;
  }
  .header h1 { font-size: 20px; color: #7be3ff; font-weight: 400; }
  .header .hint { font-size: 13px; color: #8fa6cf; }

  canvas {
    display: block;
    width: 600px; height: 290px;
    background: #111622;
    border: 2px solid #2b3e59;
    border-radius: 4px;
    cursor: grab;
  }
  canvas:active { cursor: grabbing; }

  .bottom-bar {
    display: flex; gap: 8px; align-items: center; justify-content: space-between;
  }
  .btn {
    padding: 8px 14px; border-radius: 4px; font-size: 14px; text-decoration: none;
    color: #fff; cursor: pointer; border: 2px solid #0d1018; text-align: center;
    font-family: Minecraft, "DotGothic16", monospace;
  }
  .btn-back { background: #9e2a3b; border-color: #4d131b; }
  .btn-back:hover { background: #c4374b; }
  .pill {
    background: #182236; border: 2px solid #354a6e; border-radius: 4px;
    padding: 7px 12px; font-size: 14px; color: #ffd56b;
  }
  .btn-realloc { background: #6b4c24; border-color: #3d2a12; color: #ffd56b; }
  .btn-realloc:hover { background: #8a6230; }
  .btn-use { background: #278a5b; border-color: #134a30; padding: 8px 20px; }
  .btn-use:hover { background: #31ad72; }

  .right-panel {
    width: 268px;
    background: rgba(20, 26, 40, 0.95);
    border: 3px solid #0d1018;
    box-shadow: 0 0 0 2px #3a5678, 0 18px 45px rgba(0,0,0,0.75);
    border-radius: 6px;
    padding: 16px;
    display: flex; flex-direction: column; gap: 10px;
  }
  .r-title { font-size: 19px; color: #ffd56b; border-bottom: 2px solid #2b3e59; padding-bottom: 8px; }
  .r-lvl { font-size: 15px; color: #7be3ff; }
  .r-desc { font-size: 15px; color: #d8e2f8; line-height: 1.6; flex: 1; }
</style>
</head>
<body>
<div class="shell">
  <div class="left-panel">
    <div class="header">
      <h1>__CLASS_NAME__のスキルツリー</h1>
      <div class="hint">WASDキー / 矢印ボタンで移動</div>
    </div>
    <canvas id="cv" width="600" height="290"></canvas>
    <div class="bottom-bar">
      <a class="btn btn-back" data-action="close" data-key="q">戻る</a>
      <div class="pill">ポイント: __PTS__</div>
      <a class="btn btn-realloc" data-command="strealloc">再分配 (__REALLOC__)</a>
      <a class="btn btn-use" data-command="stupgrade __TREE_ID__ __SEL_ID__">ポイントを使用</a>
    </div>
  </div>
  <div class="right-panel">
    <div class="r-title">__SEL_NAME__</div>
    <div class="r-lvl">__SEL_LVL__</div>
    <div class="r-desc">__SEL_LORE__</div>
  </div>
</div>
<script>
const TREE_ID = "__TREE_ID__";
const NODES = __NODES_JSON__;
let selectedId = "__SEL_ID__";

const cv = document.getElementById("cv");
const ctx = cv.getContext("2d");

const STEP = __STEP__;
let panX = __PAN_X__;
let panY = __PAN_Y__;

function getPos(e) {
  return {
    x: (e.offsetX !== undefined ? e.offsetX : (e.x !== undefined ? e.x : e.clientX)),
    y: (e.offsetY !== undefined ? e.offsetY : (e.y !== undefined ? e.y : e.clientY))
  };
}

function nodePos(n) {
  return { x: panX + n.x * STEP, y: panY + n.y * STEP };
}

function drawIcon(type, cx, cy, col) {
  ctx.fillStyle = col;
  ctx.strokeStyle = col;
  if (type === "sword") {
    ctx.lineWidth = 3;
    ctx.beginPath(); ctx.moveTo(cx - 8, cy + 8); ctx.lineTo(cx + 8, cy - 8); ctx.stroke();
    ctx.lineWidth = 2;
    ctx.beginPath(); ctx.moveTo(cx - 7, cy + 2); ctx.lineTo(cx - 2, cy + 7); ctx.stroke();
  } else if (type === "shield") {
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(cx - 7, cy - 7); ctx.lineTo(cx + 7, cy - 7);
    ctx.lineTo(cx + 7, cy + 1); ctx.lineTo(cx, cy + 9);
    ctx.lineTo(cx - 7, cy + 1); ctx.closePath(); ctx.stroke();
  } else if (type === "heart") {
    ctx.fillRect(cx - 7, cy - 5, 6, 5);
    ctx.fillRect(cx + 1, cy - 5, 6, 5);
    ctx.fillRect(cx - 5, cy, 10, 4);
    ctx.fillRect(cx - 2, cy + 4, 4, 3);
  } else if (type === "bolt") {
    ctx.beginPath();
    ctx.moveTo(cx + 2, cy - 9); ctx.lineTo(cx - 6, cy + 1); ctx.lineTo(cx, cy + 1);
    ctx.lineTo(cx - 2, cy + 9); ctx.lineTo(cx + 6, cy - 1); ctx.lineTo(cx, cy - 1);
    ctx.closePath(); ctx.fill();
  } else {
    ctx.beginPath();
    ctx.moveTo(cx, cy - 9); ctx.lineTo(cx + 3, cy - 3); ctx.lineTo(cx + 9, cy);
    ctx.lineTo(cx + 3, cy + 3); ctx.lineTo(cx, cy + 9); ctx.lineTo(cx - 3, cy + 3);
    ctx.lineTo(cx - 9, cy); ctx.lineTo(cx - 3, cy - 3); ctx.closePath(); ctx.fill();
  }
}

function draw() {
  ctx.clearRect(0, 0, cv.width, cv.height);

  ctx.strokeStyle = "#192133";
  ctx.lineWidth = 1;
  const gx = ((panX % 48) + 48) % 48;
  const gy = ((panY % 48) + 48) % 48;
  for (let x = gx; x < cv.width; x += 48) {
    ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, cv.height); ctx.stroke();
  }
  for (let y = gy; y < cv.height; y += 48) {
    ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(cv.width, y); ctx.stroke();
  }

  for (let i = 0; i < NODES.length; i++) {
    for (let j = i + 1; j < NODES.length; j++) {
      const a = NODES[i], b = NODES[j];
      const dx = Math.abs(a.x - b.x), dy = Math.abs(a.y - b.y);
      if ((dx === 2 && dy === 0) || (dx === 0 && dy === 2)) {
        const pa = nodePos(a), pb = nodePos(b);
        const lit = (a.lvl > 0 || a.root) && (b.lvl > 0 || b.root) && (a.lvl > 0 || b.lvl > 0);
        ctx.strokeStyle = lit ? "#4bdcff" : "#2f3c57";
        ctx.lineWidth = lit ? 5 : 4;
        ctx.beginPath();
        ctx.moveTo(pa.x, pa.y);
        ctx.lineTo(pb.x, pb.y);
        ctx.stroke();
      }
    }
  }

  // Draw empty red start circle below (0,0) at (0, 2) connected upward to (0,0)
  const startP = { x: panX, y: panY + 2 * STEP };
  const centerNode = NODES.find(n => n.x === 0 && n.y === 0);
  if (centerNode) {
    const cp = nodePos(centerNode);
    ctx.strokeStyle = centerNode.lvl > 0 ? "#4bdcff" : "#2f3c57";
    ctx.lineWidth = centerNode.lvl > 0 ? 5 : 4;
    ctx.beginPath();
    ctx.moveTo(startP.x, startP.y);
    ctx.lineTo(cp.x, cp.y);
    ctx.stroke();
  }
  ctx.fillStyle = "#5c1a24";
  ctx.beginPath();
  ctx.arc(startP.x, startP.y, 17, 0, Math.PI * 2);
  ctx.fill();
  ctx.strokeStyle = "#ff5268";
  ctx.lineWidth = 2;
  ctx.stroke();

  for (const n of NODES) {
    const p = nodePos(n);
    const isSel = n.id === selectedId;
    const isLit = n.lvl > 0;
    const isAvail = n.state === "UNLOCKABLE";

    ctx.fillStyle = isLit ? "#19435e" : (isAvail ? "#2f2a1d" : "#1a2233");
    ctx.fillRect(p.x - 18, p.y - 18, 36, 36);

    ctx.strokeStyle = isSel ? "#ffd56b" : (isLit ? "#5ee6ff" : (isAvail ? "#d4a64a" : "#3a4969"));
    ctx.lineWidth = isSel ? 3 : 2;
    ctx.strokeRect(p.x - 18, p.y - 18, 36, 36);

    drawIcon(n.icon, p.x, p.y, isLit ? "#7be3ff" : (isAvail ? "#ffd56b" : "#8fa6cf"));
  }

  // Draw directional scroll buttons inside canvas edges
  drawNavBtn(300, 18, "up");
  drawNavBtn(300, 272, "down");
  drawNavBtn(18, 145, "left");
  drawNavBtn(582, 145, "right");
}

function drawNavBtn(cx, cy, dir) {
  ctx.fillStyle = "rgba(35, 45, 70, 0.85)";
  ctx.fillRect(cx - 14, cy - 14, 28, 28);
  ctx.strokeStyle = "#4e7ab5";
  ctx.lineWidth = 2;
  ctx.strokeRect(cx - 14, cy - 14, 28, 28);
  ctx.fillStyle = "#7be3ff";
  ctx.beginPath();
  if (dir === "up") {
    ctx.moveTo(cx, cy - 6); ctx.lineTo(cx + 6, cy + 5); ctx.lineTo(cx - 6, cy + 5);
  } else if (dir === "down") {
    ctx.moveTo(cx, cy + 6); ctx.lineTo(cx + 6, cy - 5); ctx.lineTo(cx - 6, cy - 5);
  } else if (dir === "left") {
    ctx.moveTo(cx - 6, cy); ctx.lineTo(cx + 5, cy - 6); ctx.lineTo(cx + 5, cy + 6);
  } else {
    ctx.moveTo(cx + 6, cy); ctx.lineTo(cx - 5, cy - 6); ctx.lineTo(cx - 5, cy + 6);
  }
  ctx.closePath();
  ctx.fill();
}

cv.addEventListener("mousedown", e => {
  const mp = getPos(e);
  // Check nav buttons
  if (Math.abs(mp.x - 300) <= 16 && Math.abs(mp.y - 18) <= 16) { panY += 48; draw(); return; }
  if (Math.abs(mp.x - 300) <= 16 && Math.abs(mp.y - 272) <= 16) { panY -= 48; draw(); return; }
  if (Math.abs(mp.x - 18) <= 16 && Math.abs(mp.y - 145) <= 16) { panX += 48; draw(); return; }
  if (Math.abs(mp.x - 582) <= 16 && Math.abs(mp.y - 145) <= 16) { panX -= 48; draw(); return; }

  // Check nodes
  for (const n of NODES) {
    const p = nodePos(n);
    if (Math.abs(mp.x - p.x) <= 22 && Math.abs(mp.y - p.y) <= 22) {
      mcgui.sound("ui.button.click 0.5 1.2");
      mcgui.command("stopen " + n.id + " " + Math.round(panX) + " " + Math.round(panY));
      return;
    }
  }
});

document.addEventListener("keydown", e => {
  if (e.key === "w" || e.key === "W") { panY += 36; draw(); }
  else if (e.key === "s" || e.key === "S") { panY -= 36; draw(); }
  else if (e.key === "a" || e.key === "A") { panX += 36; draw(); }
  else if (e.key === "d" || e.key === "D") { panX -= 36; draw(); }
});

draw();
</script>
</body>
</html>
""";
        return tpl
                .replace("__CLASS_NAME__", className)
                .replace("__PTS__", java.lang.String.valueOf(pts))
                .replace("__REALLOC__", java.lang.String.valueOf(reallocPts))
                .replace("__TREE_ID__", esc(treeId))
                .replace("__NODES_JSON__", nodesJson)
                .replace("__SEL_ID__", esc(selId))
                .replace("__SEL_NAME__", selName)
                .replace("__SEL_LVL__", selLvl)
                .replace("__SEL_LORE__", selLore)
                .replace("__PAN_X__", initPanX)
                .replace("__PAN_Y__", initPanY)
                .replace("__STEP__", java.lang.String.valueOf(stepPx));
    }
}
