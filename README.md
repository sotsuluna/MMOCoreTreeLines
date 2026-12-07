# MMOCoreTreeLines

Paper 1.21+ 向けの MMOCore 補助＆MCGUIブリッジプラグインです。当初は MMOCore のチェストGUIスキルツリーに接続線アイテムを描画するために作られましたが、現在は **MCGUI 上でインタラクティブスキルツリーを動かすためのバックエンド** を中心に、以下の機能を担っています。

---

## 1. リポジトリ・構成ファイル

- **GitHub**: `https://github.com/sotsuluna/MMOCoreTreeLines.git` (`main`)
- **メインクラス**: `src/main/java/com/sotsuluna/mmocoretreelines/MMOCoreTreeLines.java`
- **MCGUIスキルツリー生成・操作**: `src/main/java/com/sotsuluna/mmocoretreelines/SkillTreeMcguiHelper.java`
- **Maven設定**: `pom.xml`（Java 21 / `io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT`）
- **プラグイン定義**: `src/main/resources/plugin.yml`（`depend: [MMOCore]`, `api-version: '1.21'`）

---

## 2. 提供している機能一覧

### A. MCGUI インタラクティブスキルツリー連携（`SkillTreeMcguiHelper.java`）
MCGUI 単体では MMOCore の `PlayerData` やノード強化APIに直接アクセスできないため、本プラグインがブリッジとして動作します。
- `/stopen [nodeId] [panX] [panY]`
  - プレイヤーの現在クラスに対応する `SkillTree` と `/opt/minecraft/plugins/MMOCore/skill-trees/<treeId>.yml` を読み込み、所持ポイント（ツリー固有＋`global` 合算）や各ノードの `lvl / maxLvl / NodeState` を埋め込んだ動的HTML（`plugins/MCGUI/pages/st_<uuid8>.html`）を生成して MCGUI で開きます。
  - WASD・方向ボタン・ドラッグパン、ルートノードの四角アイコン表示等にも対応しています。
- `/stupgrade <nodeId> [panX] [panY]`
  - 指定ノードを1段階強化し、MCGUI 画面を再描画します。
- `/strealloc [nodeId] [panX] [panY]`
  - リセットポイント（`skillTreeReallocationPoints`）を1消費し、中心ルートノードを含む全取得済みノードのレベルを0に戻して消費ポイントを返還します。

### B. 初期クラス転職時のスターター武器自動配布（`MMOCoreTreeLines.java`）
- `PlayerChangeClassEvent` を監視し、初期8クラス（`GLADIATOR`, `MARAUDER`, `PUGILIST`, `LANCER`, `ARCHER`, `THAUMATURGE`, `ARCANIST`, `CONJURER`）に初めて転職したプレイヤーへ `mi give` で初期武器を1回だけ配布します（`PersistentDataContainer` で重複配布を防止）。

### C. 安全なワープコマンド（`/safewarp <player> <range>`）
- MythicMobs スキル（`CUSTOM_WARP`）から呼び出される視線レイキャスト移動コマンドです。壁埋まりを防ぎつつ安全に立てる座標へテレポートします。

### D. 従来チェストGUI用ライン描画（レガシー／フォールバック）
- MMOCore の54スロット・チェストGUIスキルツリーを開いた／クリックした際、1tick遅延で空きマスに ItemsAdder 製の接続線アイテム（`h`, `v`, `ul`, `ur`, `dl`, `dr`, `tul`, `tur`, `tdl`, `tdr`, `cross`）を自動配置します。

### E. 管理コマンド
- `/treelines reload`（権限: `mmocoretreelines.admin`）

---

## 3. 主な改変ポイント（開発者・エージェント向け）

- **MCGUIスキルツリーの見た目・UI・操作を変更したい場合**:
  - `SkillTreeMcguiHelper.java` 内の HTML/CSS/JS 生成部分を編集します。ノード間隔の正規化（`stepPx`）や詳細パネル表示、パン座標の引き継ぎもこのクラス内にあります。
- **初期武器や対象クラスを追加・変更したい場合**:
  - `MMOCoreTreeLines.java` の `STARTER_WEAPONS` マップ（クラスID → `{MMOItemsタイプ, MMOItemsID}`）を編集します。上位職の初期装備配布を追加する場合もここを使えます。
- **スキルポイントや振り直し仕様を変更したい場合**:
  - `SkillTreeMcguiHelper.java` のポイント合算ロジック（`treePts + globalPts`）および `/strealloc` の返還処理を編集します。
- **チェストGUI用ライン描画を無効化したい場合**:
  - 完全に MCGUI スキルツリーのみへ移行済みであれば、`MMOCoreTreeLines.java` の `onInventoryOpen` / `onInventoryClick` / `refreshLines` を削除して軽量化できます。

---

## 4. ビルド＆デプロイ

```bash
mvn clean package
```

- 成果物: `target/MMOCoreTreeLines-1.0.0.jar`
- デプロイ: サーバーの `/opt/minecraft/plugins/MMOCoreTreeLines-1.0.0.jar` へ配置し、サーバー再起動（またはプラグインリロード）で反映します。
