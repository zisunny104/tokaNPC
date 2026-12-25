# tokaNPC

可點擊的角色插件：導覽、領獎勵、辦業務。外型可以是玩家造型或原版生物，不需要資源包。指令是 `/npc`。

角色由三個部分組成，互不寫死：

| 部分 | 內容 | 位置 |
| --- | --- | --- |
| 角色包 | 外型、台詞、點擊後做什麼 | `plugins/tokaNPC/npcs/<id>/npc.yml` |
| 擺放 | 世界、座標、面向、出現時間 | `plugins/tokaNPC/npcs.yml`，用指令維護 |
| 動作與條件 | 實際做的事 | 由其他插件註冊 |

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
greeting: [喵。, 呼嚕呼嚕……]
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
| `greeting` | 無 | 台詞，文字或清單，清單隨機取一則 |
| `use-text` | 語系檔 | 觸控裝置的互動按鈕 |
| `click` | 無 | 點一下就執行的動作，不可與 `buttons` 同時使用 |
| `buttons` | 無 | 要玩家選擇時的選單，每層最多 16 個，最多三層 |

支援的生物：`cat`、`fox`、`wolf`、`ocelot`、`rabbit`、`chicken`、`cow`、`mooshroom`、`pig`、`sheep`、`goat`、`panda`、`polar_bear`、`horse`、`donkey`、`mule`、`llama`、`camel`、`armadillo`、`sniffer`、`turtle`、`frog`、`villager`、`wandering_trader`、`iron_golem`、`snow_golem`、`copper_golem`、`parrot`、`allay`、`bee`、`axolotl`。

外型欄位無效時改用內建造型或預設值，後台提示一行；`/npc pack check` 可再次查看。

### 點一下會發生什麼

預設不開視窗。角色說的話一律是聊天訊息，只有點擊的玩家看得到，並帶角色名稱。攻擊、右鍵與觸控按鈕的效果相同。

| 角色包寫了 | 點一下 |
| --- | --- |
| 只有 `greeting` | 說一句，清單隨機 |
| `click` | 直接執行動作，用台詞回覆結果 |
| `buttons`，可用的有兩個以上 | 開選單，`greeting` 顯示在視窗內 |
| `buttons`，可用的只有一個 | 直接執行該按鈕，不開視窗 |
| `buttons`，沒有可用的 | 說 `greeting`；沒寫時說「現在沒有開放」 |

按鈕的內容是 `text` 時，一次說完，清單每項一則訊息；是 `buttons` 時，下一層也依上表判斷。動作本身可能開啟視窗，例如商店。

### 直接執行

```yaml
click:
  action: rewards.claim
  args: {activity: baker_bread}
  reply:
    done: ['這 {amount} 個麵包給你。', '趁熱吃！']
    used: 今天的已經給你囉，{next} 以後再來。
```

`click` 可用 `action`、`args`、`require`、`permission`、`when`、`reply`，意義與按鈕相同。`require`、`permission`、`when` 不符合時說 `closed` 的台詞。上一次還沒有結果時，再點不會重複執行。

### 台詞

`reply` 寫成文字或清單時，用於動作成功；寫成對照表時，依結果分別指定。沒寫的結果使用語系檔的預設。清單隨機取一則，佔位符沒有內容的台詞會略過。

| 結果 | 意義 |
| --- | --- |
| `done` | 成功 |
| `used` | 這一期已領過 |
| `full`、`partial` | 背包放不下、只放得下一部分 |
| `kept`、`review` | 暫時發不出、需管理員確認 |
| `unmet`、`closed` | 條件未達成、未開放 |
| `failed` | 其他失敗 |

`{player}` 隨時可用，其他佔位符由動作提供；`{next}` 顯示為「明天 00:00」這類說法。`rewards.claim` 的佔位符見 tokaRewards 的 `docs/ACTIVITIES.md`。

### 按鈕

`action`、`text`、`buttons` 三項恰好填一項。

| 欄位 | 說明 |
| --- | --- |
| `label`、`icon` | 文字、客戶端材質路徑 |
| `action`、`args` | 動作 ID 與參數 |
| `text` | 說明文字，清單每項一則訊息 |
| `buttons` | 子選單 |
| `require` | 條件清單 `[{id: ..., args: {...}}]`，全部成立才顯示 |
| `permission` | 需要的權限 |
| `when` | 時間規則 |
| `reply` | 動作結果的台詞 |

不符合條件、動作或條件未註冊、條件的參數不正確，或含有看不懂的欄位時，按鈕不顯示。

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

3. **角色包**：執行 `tools/pack.ps1` 產生 `output/baker-<版本>.zip`，放入 `plugins/tokaNPC/npcs/` 後執行 `/npc pack reload`。`click` 以 `activity` 參數指定活動，台詞也在這裡修改：

   ```yaml
   click:
     action: rewards.claim
     args: {activity: baker_bread}
   ```

4. **檢查**：`/npc pack check baker`，點擊執行應為正常。
5. **擺放**：站在位置上執行 `/npc place baker`，或指定座標（後台可用）：

   ```text
   /npc place baker baker-1 at <世界> <x> <y> <z> <面向>
   ```

玩家點一下就拿到麵包。背包滿時先留著，清出空位再點一下就會補發。

每日以 tokaRewards 的 `daily.timezone` 換日，角色依 tokaNPC 的 `timezone` 說出那個時刻。兩者不同時，說的時刻仍正確，只是不會是 00:00。換成其他獎勵或角色時，只需另建活動並修改 `activity`。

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

`run` 回傳 `CompletionStage<Map<String, String>>`，在事情有結果時完成，可在任何執行緒。`result` 是結果代碼（見「台詞」，也可自訂小寫代碼），其餘的鍵是台詞的佔位符；`next` 可用 ISO 8601 時刻。動作不自行傳訊息，由角色說出。`null` 表示不必說話，例如玩家關閉確認視窗。立即有結果時回傳 `CompletableFuture.completedFuture(Map.of("result", "done"))`。扣款與發獎需等實際結果。

`available` 只決定按鈕是否顯示；`click` 不檢查它，因此 `run` 要自行判斷並回報 `closed`。

權限、餘額與冷卻由提供動作的插件檢查。插件停用時自動移除其動作；tokaNPC 可能較晚啟用，請監聽 `PluginEnableEvent` 補註冊。

`dev.toka.npc.NpcClickEvent` 在玩家點擊角色時發出，可取消。

## 設定

`config.yml`：`language`、`timezone`、`max-npcs`、`look-radius`、`menu-distance`，說明見檔案內註解。文字可在 `plugins/tokaNPC/lang/` 放同名語系檔覆寫。

## 相依與授權

需要 Nukkit。tokaRewards 為選用，提供 `rewards.claim`、`rewards.activity`、`rewards.menu`。

jar 內已包含 tokaI18n（GPL-3.0）與 SnakeYAML（Apache-2.0）。Java 版本見 `pom.xml`。建置：`build.ps1`。授權 GPL-3.0。
