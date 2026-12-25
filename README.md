# tokaNPC

可點擊的角色插件：導覽、領獎勵、辦業務。外型可以是玩家造型或原版生物，不需要資源包。指令是 `/npc`。

角色由三個部分組成，互不寫死：

| 部分 | 內容 | 位置 |
| --- | --- | --- |
| 角色包 | 外型、招呼語、按鈕 | `plugins/tokaNPC/npcs/<id>/npc.yml` |
| 擺放 | 世界、座標、面向、出現時間 | `plugins/tokaNPC/npcs.yml`，用指令維護 |
| 動作與條件 | 按鈕實際做的事 | 由其他插件註冊 |

## 指令

| 指令 | 說明 |
| --- | --- |
| `/npc`、`/npc help [頁碼]` | 簡介、說明 |
| `/npc list [頁碼]`、`info <編號>` | 擺放清單、位置、狀態與按鈕問題 |
| `/npc place <角色包> [編號]` | 放在腳下，面向自己的方向 |
| `/npc place <角色包> [編號] at <世界> <x> <y> <z> [面向]` | 放在指定位置，後台可用 |
| `/npc move <編號> [at <世界> <x> <y> <z> [面向]]` | 移到腳下或指定位置；省略面向時不變 |
| `/npc turn <編號> [面向]` | 轉向 |
| `/npc show\|hide <編號>` | 顯示、隱藏 |
| `/npc name <編號> <名稱\|->` | 覆寫名稱，`-` 還原 |
| `/npc time <編號> <開始\|-> <結束\|->` | 出現期間，`-` 表示不限 |
| `/npc pack-set <編號> <角色包>` | 更換角色包 |
| `/npc remove <編號> [confirm]` | 移除 |
| `/npc tp <編號>` | 前往 |
| `/npc pack list\|reload`、`pack check <角色包>` | 清單、重新安裝與讀取、檢查 |
| `/npc actions` | 目前可用的動作與條件 |
| `/npc reload`、`status` | 重讀設定與資料、數量 |

- x、z 寫整數時取方塊中央；玩家可用 `~`。面向為角度：0 南、90 西、180 北、270 東。
- 編號只用小寫英文、數字與連字號。

| 權限 | 預設 | 用途 |
| --- | --- | --- |
| `tokaNPC.use` | 所有人 | 點擊角色、`/npc`、`/npc help` |
| `tokaNPC.admin` | OP | 其他全部 |

## 角色包

將 ZIP 放入 `plugins/tokaNPC/npcs/`，執行 `/npc pack reload`。ZIP 內為一個與 `id` 同名的資料夾。版本較新才會更新，舊版備份於 `pack-backups/`；在伺服器上改過的角色包不會被覆蓋。也可直接建立資料夾。

```yaml
id: station_cat
uuid: 5a5cf1a1-0f3a-4d0c-8c7e-0d6fd1f3b9e2   # 每個角色包不同，之後不變
version: 1.0.0
format: 1
name: 站長貓
entity: cat
pose: sit
greeting: 喵。
buttons:
  - label: 車站介紹
    text: [第一頁, 第二頁]
```

| 欄位 | 預設 | 說明 |
| --- | --- | --- |
| `id`、`uuid`、`version`、`format`、`name` | 必填 | `format` 為 1 |
| `entity` | `player` | `player` 或支援的生物 |
| `skin` | 內建造型 | 包內 PNG，64×64 或 128×128 |
| `arms` | `wide` | `wide`、`slim` |
| `hand`、`armor` | 無 | 物品識別碼；`armor` 可填 `head`、`chest`、`legs`、`feet` |
| `baby`、`variant`、`color` | 無 | 只用於支援的生物 |
| `pose` | `stand` | `stand`、`sit`；`sit` 只用於支援的生物 |
| `scale` | `1.0` | 0.25–3.0 |
| `name-visible` | `always` | `always`、`look`、`never` |
| `look-at-player` | `true` | 有人靠近時轉頭 |
| `greeting` | 無 | 文字或清單，清單隨機取一則 |
| `use-text` | 語系檔 | 觸控裝置的互動按鈕 |
| `buttons` | 無 | 每層最多 16 個，最多三層 |

支援的生物：`cat`、`fox`、`wolf`、`ocelot`、`rabbit`、`chicken`、`cow`、`mooshroom`、`pig`、`sheep`、`goat`、`panda`、`polar_bear`、`horse`、`donkey`、`mule`、`llama`、`camel`、`armadillo`、`sniffer`、`turtle`、`frog`、`villager`、`wandering_trader`、`iron_golem`、`snow_golem`、`copper_golem`、`parrot`、`allay`、`bee`、`axolotl`。

外型欄位無效時改用內建造型或預設值，後台提示一行；`/npc pack check` 可再次查看。

### 按鈕

`action`、`text`、`buttons` 三項恰好填一項。

| 欄位 | 說明 |
| --- | --- |
| `label`、`icon` | 文字、客戶端材質路徑 |
| `action`、`args` | 動作 ID 與參數 |
| `text` | 說明文字，清單每項一頁 |
| `buttons` | 子選單 |
| `require` | 條件清單 `[{id: ..., args: {...}}]`，全部成立才顯示 |
| `permission` | 需要的權限 |
| `when` | 時間規則 |
| `reply` | 動作完成且成功後說的話 |

不符合條件、動作或條件未註冊、條件的參數不正確，或含有看不懂的欄位時，按鈕不顯示。沒有可用按鈕時，角色只說招呼語。

### 時間規則

用於按鈕與擺放的 `when`。所列條件全部符合才成立，省略的不限制。

```yaml
when:
  from: '2026-12-24'                      # 含；可加時間與時區，如 2026-12-24T18:00:00+08:00
  until: '2026-12-27'                     # 不含
  days: [sat, sun]                        # mon tue wed thu fri sat sun
  times: ['07:00-09:00', '22:00-02:00']   # 跨午夜算開始的那一天；時段不可重疊
  zone: Asia/Taipei                       # 省略時用 config.yml 的 timezone
```

擺放的星期與時段需在 `npcs.yml` 填寫後執行 `/npc reload`。

## 範例：每天領一次的麵包師傅

需要 tokaRewards。獎勵的內容與次數在 tokaRewards 設定，角色只負責呼叫。

1. **獎勵包**：手持麵包，執行 `/reward packitem bread 1` 並確認，建立 ID 為 `bread` 的獎勵包。固定數量可直接改指令的數字；要每次隨機 3–6 個，建好後在 `/reward admin` 的「修改數量」填 `3-6`。
2. **活動**：`/reward admin` → 建立活動：

   | 欄位 | 值 |
   | --- | --- |
   | 活動 ID | `baker_bread` |
   | 獎勵包 | `bread` |
   | 開放活動 | 開 |
   | 開始時間 | 現在或更早 |
   | 結束時間 | 清空，表示無限期 |
   | 領取週期 | 每日 |
   | 每人每期次數 | 1 |

3. **角色包**：執行 `tools/pack.ps1` 產生 `output/baker-<版本>.zip`，放入 `plugins/tokaNPC/npcs/` 後執行 `/npc pack reload`。領取按鈕以 `activity` 參數指定活動：

   ```yaml
   action: rewards.claim
   args: {activity: baker_bread}
   ```

4. **檢查**：`/npc pack check baker`，按鈕應全部正常。
5. **擺放**：站在位置上執行 `/npc place baker`，或指定座標（後台可用）：

   ```text
   /npc place baker baker-1 at <世界> <x> <y> <z> <面向>
   ```

每日以 tokaRewards 的 `daily.timezone` 換日。換成其他獎勵或角色時，只需另建活動並修改 `activity`。

## 給其他插件

公開靜態方法在 `dev.toka.npc.Main`，只用 JDK 與 Nukkit 型別，可用反射呼叫。需在主執行緒、tokaNPC 啟用後呼叫。

| 方法 | 用途 |
| --- | --- |
| `registerAction(Plugin, id, name, description, String[] required, String[] optional, BiPredicate available, BiFunction run)` | 註冊或更新動作 |
| `unregisterAction(Plugin, id)` | 移除動作 |
| `registerCondition(Plugin, id, description, String[] required, String[] optional, BiPredicate test)` | 註冊 `require` 用的條件 |
| `registerActionCheck(Plugin, id, Function check)` | 檢查參數，供 `/npc pack check` 使用 |
| `actions()` | 已註冊的動作 ID |

回呼收到玩家與不可修改的參數表，另含 `npc.id`、`npc.pack`、`npc.world`、`npc.x`、`npc.y`、`npc.z`。`available` 與 `test` 需快速且不讀寫檔案。

`run` 回傳 `CompletionStage<Boolean>`，在事情有結果時完成，可在任何執行緒：`true` 辦成，角色說 `reply`；`false` 沒辦成，且已告訴玩家原因；`null` 玩家自行放棄，例如關閉確認視窗。立即有結果時回傳 `CompletableFuture.completedFuture(true)`。扣款與發獎需等實際結果。

權限、餘額與冷卻由提供動作的插件檢查。插件停用時自動移除其動作；tokaNPC 可能較晚啟用，請監聽 `PluginEnableEvent` 補註冊。

`dev.toka.npc.NpcClickEvent` 在玩家點擊角色時發出，可取消。

## 設定

`config.yml`：`language`、`timezone`、`max-npcs`、`look-radius`、`menu-distance`，說明見檔案內註解。文字可在 `plugins/tokaNPC/lang/` 放同名語系檔覆寫。

## 相依與授權

需要 Nukkit。tokaRewards 為選用，提供 `rewards.claim`、`rewards.activity`、`rewards.menu`。

jar 內已包含 tokaI18n（GPL-3.0）與 SnakeYAML（Apache-2.0）。Java 版本見 `pom.xml`。建置：`build.ps1`。授權 GPL-3.0。
