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
        PlayerData data = PlayerData.get(player);
        String classId = data.getProfess().getId().toLowerCase();
        String className = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', data.getProfess().getName()));

        SkillTree tree = MMOCore.plugin.skillTreeManager.get(classId);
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
        int globalPts = data.getSkillPoints();
        int totalPts = treePts + globalPts;
        int reallocPts = data.getAttributeReallocationPoints();

        StringBuilder nodesJson = new StringBuilder("[");
        List<SkillTreeNode> nodes = new ArrayList<>(tree.getNodes());
        for (int i = 0; i < nodes.size(); i++) {
            SkillTreeNode n = nodes.get(i);
            int lvl = data.getNodeLevel(n);
            int maxLvl = n.getMaxLevel();
            NodeState state = data.getNodeState(n);
            String name = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', n.getName()));

            StringBuilder lb = new StringBuilder();
            if (treeCfg != null) {
                List<String> cfgLore = treeCfg.getStringList("nodes." + n.getId() + ".lores." + lvl);
                if (cfgLore.isEmpty()) {
                    cfgLore = treeCfg.getStringList("nodes." + n.getId() + ".lores.0");
                }
                for (String l : cfgLore) {
                    if (lb.length() > 0) lb.append("\\n");
                    lb.append(esc(ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', l))));
                }
            }
            if (lb.length() == 0) {
                try {
                    List<String> lines = n.getLore(data);
                    if (lines != null) {
                        for (String l : lines) {
                            if (lb.length() > 0) lb.append("\\n");
                            lb.append(esc(ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', l))));
                        }
                    }
                } catch (Exception ignored) {}
            }

            int x = n.getCoordinates().getX();
            int y = n.getCoordinates().getY();
            String icon = detectIcon(name + " " + lb);
            boolean isRoot = (x == 0 && y == 0);

            if (i > 0) nodesJson.append(",");
            nodesJson.append(String.format(
                    "{\"id\":\"%s\",\"name\":\"%s\",\"x\":%d,\"y\":%d,\"lvl\":%d,\"max\":%d,\"state\":\"%s\",\"lore\":\"%s\",\"icon\":\"%s\",\"root\":%b}",
                    esc(n.getId()), esc(name), x, y, lvl, maxLvl, state.name(), lb.toString(), icon, isRoot
            ));
        }
        nodesJson.append("]");

        String pageName = "st_" + player.getUniqueId().toString().replace("-", "").substring(0, 8);
        String html = buildHtml(className, tree.getId(), totalPts, reallocPts, nodesJson.toString(), selectedNodeId);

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

        NodeIncrementResult res = data.canIncrementNodeLevel(node);
        if (res == NodeIncrementResult.SUCCESS) {
            data.addNodeLevels(node, 1);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
            player.sendMessage(Component.text("§a「" + ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', node.getName())) + "」を習得・強化しました！"));
        } else {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
            player.sendMessage(Component.text("§cポイント不足または前提条件未達成のため強化できません。"));
        }
        openFor(plugin, player, nodeId);
    }

    public static void reallocate(JavaPlugin plugin, Player player) {
        PlayerData data = PlayerData.get(player);
        if (data.getAttributeReallocationPoints() <= 0) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
            player.sendMessage(Component.text("§c再分配ポイントが不足しています。"));
            return;
        }
        data.clearSkillTrees();
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.2f);
        player.sendMessage(Component.text("§eスキルツリーを再分配しました！"));
        openFor(plugin, player, "");
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    private static String buildHtml(String className, String treeId, int pts, int reallocPts, String nodesJson, String selId) {
        String tpl = """
<!doctype html>
<html lang="ja">
<head>
<meta charset="utf-8">
<title>スキルツリー</title>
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
    background: rgba(20, 26, 40, 0.95);
    border: 3px solid #0d1018;
    box-shadow: 0 0 0 2px #3a5678, 0 18px 45px rgba(0,0,0,0.75);
    border-radius: 6px;
    padding: 16px 20px;
    display: flex; flex-direction: column; gap: 12px;
  }
  .header {
    display: flex; justify-content: space-between; align-items: center;
    border-bottom: 2px solid #2b3e59; padding-bottom: 8px;
  }
  .header h1 { font-size: 22px; color: #7be3ff; font-weight: 400; }
  .header .hint { font-size: 14px; color: #8fa6cf; }

  canvas {
    display: block;
    width: 880px; height: 310px;
    background: #111622;
    border: 2px solid #2b3e59;
    border-radius: 4px;
    cursor: grab;
  }
  canvas:active { cursor: grabbing; }

  .bottom-bar {
    display: flex; gap: 10px; align-items: center; justify-content: space-between;
  }
  .btn {
    padding: 9px 18px; border-radius: 4px; font-size: 15px; text-decoration: none;
    color: #fff; cursor: pointer; border: 2px solid #0d1018; text-align: center;
    font-family: Minecraft, "DotGothic16", monospace;
  }
  .btn-back { background: #9e2a3b; border-color: #4d131b; }
  .btn-back:hover { background: #c4374b; }
  .pill {
    background: #182236; border: 2px solid #354a6e; border-radius: 4px;
    padding: 8px 14px; font-size: 15px; color: #ffd56b;
  }
  .btn-realloc { background: #6b4c24; border-color: #3d2a12; color: #ffd56b; }
  .btn-realloc:hover { background: #8a6230; }
  .btn-use { background: #278a5b; border-color: #134a30; padding: 9px 24px; }
  .btn-use:hover { background: #31ad72; }
</style>
</head>
<body>
<div class="panel">
  <div class="header">
    <h1>__CLASS_NAME__のスキルツリー</h1>
    <div class="hint">ドラッグで自由にスクロール</div>
  </div>
  <canvas id="cv" width="880" height="310"></canvas>
  <div class="bottom-bar">
    <a class="btn btn-back" data-action="close" data-key="q">戻る</a>
    <div class="pill">ポイント: __PTS__</div>
    <a class="btn btn-realloc" id="btnRealloc">再分配 (__REALLOC__)</a>
    <a class="btn btn-use" id="btnUse">ポイントを使用</a>
  </div>
</div>
<script>
const TREE_ID = "__TREE_ID__";
const NODES = __NODES_JSON__;
let selectedId = "__SEL_ID__";
if (!selectedId && NODES.length > 0) selectedId = NODES[0].id;

const cv = document.getElementById("cv");
const ctx = cv.getContext("2d");

const TREE_W = 590;
let panX = TREE_W / 2;
let panY = cv.height / 2;
let dragging = false;
let dragMoved = false;
let lastX = 0, lastY = 0;

function nodePos(n) {
  return { x: panX + n.x * 48, y: panY + n.y * 48 };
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

  // Left tree area (clipped)
  ctx.save();
  ctx.beginPath();
  ctx.rect(0, 0, TREE_W, cv.height);
  ctx.clip();

  ctx.strokeStyle = "#192133";
  ctx.lineWidth = 1;
  const gx = ((panX % 48) + 48) % 48;
  const gy = ((panY % 48) + 48) % 48;
  for (let x = gx; x < TREE_W; x += 48) {
    ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, cv.height); ctx.stroke();
  }
  for (let y = gy; y < cv.height; y += 48) {
    ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(TREE_W, y); ctx.stroke();
  }

  for (let i = 0; i < NODES.length; i++) {
    for (let j = i + 1; j < NODES.length; j++) {
      const a = NODES[i], b = NODES[j];
      const dx = Math.abs(a.x - b.x), dy = Math.abs(a.y - b.y);
      if ((dx === 2 && dy === 0) || (dx === 0 && dy === 2) || (dx <= 1 && dy <= 1)) {
        const pa = nodePos(a), pb = nodePos(b);
        const lit = a.lvl > 0 && b.lvl > 0;
        ctx.strokeStyle = lit ? "#4bdcff" : "#2f3c57";
        ctx.lineWidth = lit ? 5 : 4;
        ctx.beginPath();
        ctx.moveTo(pa.x, pa.y);
        ctx.lineTo(pb.x, pb.y);
        ctx.stroke();
      }
    }
  }

  for (const n of NODES) {
    const p = nodePos(n);
    const isSel = n.id === selectedId;
    const isLit = n.lvl > 0;
    const isAvail = n.state === "UNLOCKABLE";

    if (n.root) {
      ctx.fillStyle = isLit ? "#7a1f2b" : "#4a161e";
      ctx.beginPath();
      ctx.arc(p.x, p.y, 18, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = isSel ? "#ffd56b" : "#ff5268";
      ctx.lineWidth = isSel ? 3 : 2;
      ctx.stroke();
    } else {
      ctx.fillStyle = isLit ? "#19435e" : (isAvail ? "#2f2a1d" : "#1a2233");
      ctx.fillRect(p.x - 18, p.y - 18, 36, 36);

      ctx.strokeStyle = isSel ? "#ffd56b" : (isLit ? "#5ee6ff" : (isAvail ? "#d4a64a" : "#3a4969"));
      ctx.lineWidth = isSel ? 3 : 2;
      ctx.strokeRect(p.x - 18, p.y - 18, 36, 36);

      drawIcon(n.icon, p.x, p.y, isLit ? "#7be3ff" : (isAvail ? "#ffd56b" : "#8fa6cf"));
    }
  }
  ctx.restore();

  // Right info panel drawn directly on canvas
  ctx.fillStyle = "#161d2e";
  ctx.fillRect(TREE_W, 0, cv.width - TREE_W, cv.height);
  ctx.strokeStyle = "#2b3e59";
  ctx.lineWidth = 2;
  ctx.beginPath(); ctx.moveTo(TREE_W, 0); ctx.lineTo(TREE_W, cv.height); ctx.stroke();

  const sel = NODES.find(x => x.id === selectedId);
  if (sel) {
    const rx = TREE_W + 18;
    const maxW = cv.width - rx - 14;
    ctx.textAlign = "left";
    ctx.fillStyle = "#ffd56b";
    ctx.font = "18px DotGothic16, monospace";
    ctx.fillText(sel.name, rx, 36);

    ctx.strokeStyle = "#2b3e59";
    ctx.beginPath(); ctx.moveTo(rx, 48); ctx.lineTo(cv.width - 18, 48); ctx.stroke();

    ctx.fillStyle = "#7be3ff";
    ctx.font = "15px DotGothic16, monospace";
    ctx.fillText("レベル: " + sel.lvl + " / " + sel.max, rx, 74);

    ctx.fillStyle = "#d8e2f8";
    ctx.font = "15px DotGothic16, monospace";
    const rawLines = (sel.lore || "説明はありません。").split("\\n");
    let ly = 110;
    for (const raw of rawLines) {
      let cur = "";
      for (const ch of raw) {
        if (ctx.measureText(cur + ch).width > maxW) {
          ctx.fillText(cur, rx, ly);
          ly += 22;
          cur = ch;
        } else {
          cur += ch;
        }
      }
      if (cur) {
        ctx.fillText(cur, rx, ly);
        ly += 22;
      }
    }
  }
}

cv.addEventListener("mousedown", e => {
  if (e.offsetX > TREE_W) return;
  dragging = true;
  dragMoved = false;
  lastX = e.offsetX;
  lastY = e.offsetY;
});

cv.addEventListener("mousemove", e => {
  if (!dragging) return;
  const dx = e.offsetX - lastX;
  const dy = e.offsetY - lastY;
  if (Math.abs(dx) > 2 || Math.abs(dy) > 2) dragMoved = true;
  panX += dx;
  panY += dy;
  lastX = e.offsetX;
  lastY = e.offsetY;
  draw();
});

cv.addEventListener("mouseup", e => {
  if (!dragging) return;
  dragging = false;
  if (!dragMoved && e.offsetX <= TREE_W) {
    for (const n of NODES) {
      const p = nodePos(n);
      if (Math.abs(e.offsetX - p.x) <= 20 && Math.abs(e.offsetY - p.y) <= 20) {
        selectedId = n.id;
        draw();
        mcgui.sound("ui.button.click 0.5 1.2");
        break;
      }
    }
  }
});

document.getElementById("btnUse").addEventListener("click", () => {
  if (selectedId) {
    mcgui.command("stupgrade " + TREE_ID + " " + selectedId);
  }
});

document.getElementById("btnRealloc").addEventListener("click", () => {
  mcgui.command("strealloc");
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
                .replace("__SEL_ID__", esc(selId));
    }
}
