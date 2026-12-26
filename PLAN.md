# tokaNPC 規劃

依據目前原始碼查證後寫成。標示「需遊戲內確認」的項目，原始碼看不出客戶端的實際表現。

## 1. 目標與範圍

- 導覽、領獎勵、辦業務、活動角色；之後可走動、驗票、當列車司機。
- 外型可以是玩家造型，也可以是原版動物或生物。兩者都不需要資源包。
- tokaNPC 只負責四件事：外型、擺放、選單、走動。「能做什麼」由各插件註冊，tokaNPC 不認得任何業務。
- 角色內容放在角色包，擺放位置放在伺服器資料，兩者分開。
- 不做：自動尋路、戰鬥、交易介面、自由對話、角色包執行指令。
- 不需要改核心。

## 2. 架構

```text
角色包 npc.yml ─┐
擺放 npcs.yml ──┼─ tokaNPC（實體、選單、走動）── 動作登記表 ← tokaRewards、tokaShop、tokaPortal、tokaRegions、tokaTrain
內建預設造型 ───┘
```

套件由下往上排列，只能使用排在前面的套件，由 `PackageOrderTest` 檢查：

| 套件（`dev.toka.npc.`） | 內容 | 使用 |
| --- | --- | --- |
| `util` | `Schedule` 時間規則、`Note` 可翻譯的提示、`Texts` 語系、`Settings`、`Permissions`、`WarnOnce`、`YamlCodec` | 無 |
| `look` | `Appearance` 角色包寫的外型 → `LookResolver` 判定 → `Look` 實際顯示；`SkinLoader`、`Species` | util |
| `pack` | `NpcPack`、`PackRegistry`、`PackInstaller` | look、util |
| `action` | `ActionRegistry`：其他插件註冊的動作與條件 | pack、util |
| `entity` | `NpcEntity` 共同介面、`HumanNpc`、`CreatureNpc`、`EntityRules` 共同行為 | pack、look |
| `place` | `Placement`、`PlacementStore`、`Spawner` 生成與補回、`Gaze` 轉頭 | entity、pack、util |
| `menu` | `ClickListener`、`MenuController` | place、entity、action、pack、util |
| `command` | `NpcCommand`、`Completion` | place、action、pack、util |
| 根 | `Main`（組裝、生命週期、公開 API）、`NpcClickEvent` | 全部 |

- 其他套件不使用 `Main`；需要的物件由建構子傳入，需要 `Main` 處理的事以介面或函式傳入。
- 對外只保證 `Main` 的公開靜態方法與 `NpcClickEvent`；其他 `public` 只供跨套件使用。
- 字尾說明職責：`Registry` 登記、`Store` 存檔、`Loader` 讀取、`Resolver` 判定、`Listener` 接事件、`Installer` 安裝、`Controller` 處理視窗流程、`Codec` 轉換格式。不使用只差一個 s 的名稱。
- 兩種實體的核心父類別不同，父類別已有的方法優先於介面預設方法，所以各自覆寫，內容只轉呼叫 `EntityRules` 或回傳固定值。
- 角色在世界中的編號是 `NpcEntity.Role.id()`，選單、事件與 `npc.id` 都用它：擺放的角色為擺放編號，臨時角色（D1）為 `<插件>:<序號>`。
- 之後的類別：`look` 放姿勢與動畫的登記；`place` 放 `Reactor`（反應）、`Walker`、`WalkPath`；`entity` 放 `ModelNpc`；管理視窗 `AdminWindow` 放 `command`。`action` 在 `place` 之下，反應的 `require` 才能直接使用。

專案設定比照 tokaSigns 的 `pom.xml`（Java 21、JUnit 4、shade 重新定位 tokaI18n 與 SnakeYAML），不需要 tokaStorage。`plugin.yml` 使用 `load: POSTWORLD`，只宣告權限；指令在程式內註冊。授權 GPL-3.0。

## 2.1 基礎積木

每個角色都由下面幾塊組合，換角色只改設定，不寫程式。新需求先看能否組出來；組不出來時，補一塊通用積木或註冊一個通用動作，不做單一角色專用的功能。

| 積木 | 決定什麼 | 寫在哪 |
| --- | --- | --- |
| 外型與姿勢 | 玩家造型或生物、手持物、坐姿 | 角色包 |
| 反應 | 靠近、點擊、成功時的表現（第 2.2 節） | 角色包 |
| 內容 | 台詞、`click` 直接執行的動作，或 `buttons` 選單 | 角色包 |
| 條件 `require` | 其他插件判斷的前提，例如持有物品、任務進度 | 各插件註冊的條件 |
| 時間規則 `when` | 什麼時候出現、按鈕什麼時候有 | 角色包的按鈕、擺放資料 |
| 權限 `permission` | 誰看得到按鈕 | 角色包 |
| 擺放與行為 | 位置、定點或巡邏 | 伺服器擺放資料 |
| 獎勵與次數 | 給什麼、多久一次 | tokaRewards 的獎勵包與活動 |
| 業務 | 買賣、傳送、車票等 | 各插件註冊的動作 |

組合例子：

| 角色 | 組法 |
| --- | --- |
| 麵包師傅 | `click` 執行 `rewards.claim`，各種結果的台詞，活動為每日一次、無限期 |
| 導覽員 | 說話按鈕 + `portal.point` |
| 櫃台 | `regions.household`、`shop.open` |
| 節慶角色 | 任一角色包 + 擺放的 `when` 設日期區間 + 限定活動 |
| 站長貓 | 生物外型 + 招呼語 |

### 時間規則

一種格式用在所有地方。所列條件全部符合才成立，省略的不限制。以現實時間計算。

```yaml
when:
  from: '2026-12-24T00:00:00+08:00'   # 起，含
  until: '2026-12-27T00:00:00+08:00'  # 迄，不含
  days: [sat, sun]
  times: ['07:00-09:00', '17:00-19:00']  # 到分鐘；起大於迄表示跨午夜，算起始那一天
  zone: Asia/Taipei                    # 省略時用插件設定
```

`from`、`until` 可只寫日期，或省略時區（用規則的時區）；`times` 的結束可寫 `24:00`，時段重疊、未知欄位都視為錯誤。按鈕的 `when` 含未知欄位時隱藏該按鈕，其他錯誤整包不載入；擺放的 `when` 有錯時保留資料但不出現。

tokaRewards 的活動週期增加 `window`（A14）：`times` 裡每個時段各可領 `limit` 次，錯過不補。原本的 `once`、`daily` 不變。

## 2.2 姿勢與反應

姿勢與反應已實作；實際寫法以 [教學](docs/TUTORIAL.md) 為準，遊戲內待確認項目見 [TODO](TODO.md)。

| 種類 | 欄位 | 意思 | 誰看得到 | 可用的限制 |
| --- | --- | --- | --- | --- |
| 姿勢 | `pose` | 一直維持。一個名稱，或一份清單；清單取第一條符合的，都不符合時站立 | 所有人 | `when` |
| 反應 | `reactions` | 某件事發生時做一次，做完回到姿勢 | 所有人；`say` 只給觸發的玩家 | `when`、`require`、`cooldown` |

```yaml
pose:
  - {name: sleep, when: {times: ['22:00-06:00']}}
  - sneak
reactions:
  - {on: near, play: wave, say: 歡迎光臨。, cooldown: 30}
  - {on: success, play: clap}
```

用詞固定，避免混淆：

| 詞 | 只指 |
| --- | --- |
| 動作（`action`） | 其他插件註冊、玩家點擊或按下按鈕才執行的業務 |
| 姿勢（`pose`） | 長期維持的樣子 |
| 反應（`reactions`） | 觸發後的一次性表現 |
| 動畫（`play`） | 反應播放的內容，如揮手、拍手 |

規則：

- 觸發 `on`：`near` 玩家走進 `look-radius` 的那一刻；`click` 點擊且未被取消；`success`、`refused` 動作的結果（第 6 節）：`done`、`partial` 為成功，其他代碼為未成功，回傳 `null` 時兩者都不觸發。
- 每條反應至少有 `play` 或 `say` 一項。反應不能執行動作：扣款、發獎只能由玩家點擊開始。
- `cooldown` 為秒數，每位玩家分開計算；離線即清除。
- 姿勢所有人都看得到，沒有特定玩家，因此不能用 `require`。
- 既有欄位不變：`greeting` 是點擊時的台詞或選單內文，`reply` 是動作結果的台詞，`look-at-player` 是持續的轉頭。反應不取代它們。
- 含未知欄位的姿勢或反應略過並警告一行，不影響整包；`on` 不認得時相同。含 `.` 的 `on`（如 `train.arrive`）保留給日後由插件觸發。
- 與走動同時存在時，依序為：坐、睡等不能移動的姿勢成立時停在原地；有人靠近、開著選單或播放反應時暫停；其餘時間走動。姿勢 `sneak` 可以邊走邊維持。睡覺時不轉頭。

姿勢與動畫各以名稱登記在 `look`，新增一種只加一列資料，不改角色包格式；不支援該外型時忽略並警告一行。核心有 `EmotePacket`、`AnimateEntityPacket`、`AnimatePacket`、`EntityEventPacket`；客戶端實際表現需遊戲內確認。

## 3. 角色包

ZIP 放 `plugins/tokaNPC/npcs/`，重啟或 `/npc pack reload` 時安裝。規則比照 tokaTrain 的 `PackInstaller`：

- ZIP 內只能有一個資料夾，名稱等於 `id`。路徑含 `..`、連結、超過 1024 個項目或解壓超過 32 MiB 時拒絕。
- 同 `id` 且同 `uuid` 才能更新，只接受較新版本。`uuid` 已被別的包使用時拒絕。
- 安裝後寫 `.installed` 摘要；本機改過的包不覆寫。更新前備份到 `pack-backups/`。

```text
baker/
├── npc.yml
└── skin.png        選填
```

### npc.yml 欄位

| 欄位 | 必填 | 預設 | 說明 |
| --- | --- | --- | --- |
| `id` | 是 | | `[a-z][a-z0-9_-]{0,31}`，同資料夾名 |
| `uuid` | 是 | | 固定不變 |
| `version` | 是 | | 三段數字，如 `1.0.0` |
| `format` | 是 | | `1` |
| `title` | 否 | 空 | 稱號，48 字以內；頭頂與聊天顯示成 `[稱號-名字]` |
| `name` | 是 | | 名字，48 字以內；沒有稱號時可含色碼 |
| `entity` | 否 | `player` | `player`，或第 4.3 節允許的原版生物，如 `cat` |
| `skin` | 否 | 內建造型 | 包內 PNG 檔名，只用於 `player` |
| `arms` | 否 | `wide` | `wide` 或 `slim`，只用於 `player` |
| `hand` | 否 | 無 | 手持物識別碼，只用於 `player` |
| `armor` | 否 | 無 | `head`、`chest`、`legs`、`feet`，只用於 `player` |
| `baby` | 否 | `false` | 幼體，只用於生物 |
| `variant` | 否 | `0` | 變種編號，只用於生物 |
| `color` | 否 | `0` | 顏色 0–15，用於羊毛等 |
| `pose` | 否 | `stand` | `stand` 或 `sit`；`sit` 只用於支援的生物。之後可寫成清單（第 2.2 節） |
| `scale` | 否 | `1.0` | 0.25–3.0 |
| `name-visible` | 否 | `always` | `always`、`look`、`never` |
| `look-at-player` | 否 | `true` | 有人靠近時轉頭 |
| `greeting` | 否 | 空 | 點擊時說的話；開選單時為視窗內文。字串或清單，清單時隨機一則 |
| `use-text` | 否 | 語系檔預設 | 觸控裝置的互動按鈕文字 |
| `click` | 否 | 無 | 點一下就執行的動作；欄位同按鈕的 `action`、`args`、`require`、`permission`、`when`、`reply`。與 `buttons` 並存時整包不載入 |
| `buttons` | 否 | 空 | 要玩家選擇時的選單，最多 16 個 |

`buttons` 每項：

| 欄位 | 必填 | 說明 |
| --- | --- | --- |
| `label` | 是 | 按鈕文字 |
| `icon` | 否 | 客戶端材質路徑，如 `textures/items/bread` |
| `action` | 與 `text`、`buttons` 三擇一 | 已註冊的動作 ID |
| `args` | 否 | 字串對字串；鍵不可用 `npc.` 開頭 |
| `buttons` | 三擇一 | 子選單，格式相同，最多三層 |
| `require` | 否 | 條件清單，每項 `{id, args}`，全部成立才顯示 |
| `reply` | 否 | 結果的台詞：文字或清單只用於成功，對照表依結果代碼指定（第 6 節）；沒寫的用語系檔預設 |
| `text` | 三擇一 | 導覽文字，按下後一次說完，清單的每一項是一則訊息 |
| `permission` | 否 | 沒有此權限時隱藏 |
| `when` | 否 | 時間規則（第 2.1 節），不符合時隱藏 |

角色層級的未知欄位記警告後忽略。按鈕內的未知欄位、或 `require` 指到沒註冊的條件、給了條件不認得的參數，該按鈕隱藏：寧可不顯示，也不能在少了限制的情況下顯示。動作是否存在不在載入時判斷，因為提供動作的插件可能較晚啟用；開選單時才判斷。`click` 有上述問題時不執行，說 `closed` 或 `failed` 的台詞。

### 錯誤處理

| 問題 | 結果 |
| --- | --- |
| 識別欄位、`name`、`click`、`buttons` 格式錯誤 | 整包不載入，保留舊版 |
| `skin` 未填 | 使用內建造型，不警告 |
| `skin` 檔案不存在、不是 PNG、尺寸不合 | 使用內建造型，警告一行 |
| `entity` 不認得或不允許 | 使用 `player` 加內建造型，警告一行 |
| `hand`、`armor`、`variant` 等外型選項無效 | 忽略該選項，警告一行 |

### 範例

```yaml
id: baker
uuid: 0b0f0b52-6a0e-4a7e-9d5e-3a1f6c1c7a10
version: 1.0.0
format: 1
name: §6麵包師傅
skin: skin.png
hand: minecraft:bread
click:
  action: rewards.claim
  args: {activity: baker_bread}
  reply:
    done: 剛出爐的，小心燙！這 {amount} 個麵包給你。
    used: 今天的麵包已經給你囉，{next} 以後再來找我吧。
```

```yaml
id: station_cat
uuid: 5a5cf1a1-0f3a-4d0c-8c7e-0d6fd1f3b9e2
version: 1.0.0
format: 1
name: 站長貓
entity: cat
variant: 3
pose: sit
greeting: 喵。
```

## 4. 外型

### 4.1 玩家造型（`HumanNpc extends EntityHuman`）

核心 `Skin.isValid()` 不通過時，`EntityHuman.spawnTo` 會丟出例外，因此生成前必須先檢查。需要的欄位：

| 欄位 | 要求 | 做法 |
| --- | --- | --- |
| 圖片 | 寬至少 64、高至少 32、RGBA 資料最多 262144 位元組 | 只接受 64×64 與 128×128 |
| `skinId` | 非空，少於 100 字元 | 設定圖片與造型後呼叫 `generateSkinId` |
| `skinResourcePatch` | 含 `geometry.default` 的 JSON | `Skin.GEOMETRY_CUSTOM`，細手臂用 `GEOMETRY_CUSTOM_SLIM` 並設 `armSize` 為 `slim` |
| `geometryData` | **不可為 null，至少 2 字元的有效 JSON** | 先用 `{}`，由客戶端套用內建人形 |
| `trusted` | 預設 `true` | 保持預設 |

- `geometryData` 為 `{}` 時能否正常顯示，需遊戲內確認。不行就改附自製的人形 geometry（自訂名稱 `geometry.toka.npc`），只需改 `SkinLoader`。
- `EntityHuman.initEntity` 會直接讀取皮膚，建構前沒有皮膚會出錯。建構時把皮膚放進 NBT 的 `Skin`（含 `Data`、`SkinImageWidth`、`SkinImageHeight`、`ModelId`、`SkinResourcePatch`、`GeometryData`、`ArmSize`），完成後再 `setSkin` 為共用物件以節省記憶體。
- 讀 PNG 時先看檔案大小（上限 1 MiB）與尺寸，再解碼。
- 內建造型為原創 64×64 圖，放 `src/main/resources/skins/default.png`，由 `tools/skin.py` 產生。不使用官方素材。內建圖也讀不到時，以程式產生純色圖，確保一定有外型。

### 4.2 動物與生物（`CreatureNpc extends Entity`）

**不使用核心的 `EntityCat` 等類別**，那些類別帶有 AI、掉落、交易與雷擊變身。`CreatureNpc` 直接繼承 `Entity`，只把 `getNetworkId()` 回傳成該生物的編號，客戶端就會畫出該生物。因此：

- 沒有 AI、不會自然消失，也不會觸發餵食、染色、剪毛、騎乘、拴繩、命名牌與交易。
- 不是 `EntityLiving`，箭、爆炸、礦車與船不會作用於它。
- 不是 `EntityCreature`，tokaAnchor 的生物清理不會移除它。

編號由 `AddEntityPacket.LEGACY_IDS` 反查，`villager` 對應新版 `minecraft:villager_v2`。寬高由 `Species` 自備，參考核心各類別的數值。

外型選項寫入實體資料：

| 選項 | 實體資料 | 依據 |
| --- | --- | --- |
| `variant` | `DATA_VARIANT` | 核心用於馬、羊駝、鸚鵡、哞菇；貓、狐狸、兔子、村民需遊戲內確認 |
| `color` | `DATA_COLOR` | 核心用於羊；狼的項圈需遊戲內確認 |
| `baby` | `DATA_FLAG_BABY` 加縮小比例 | 核心未實作幼體，需遊戲內確認 |
| `pose: sit` | `DATA_FLAG_SITTING`，貓、狼、鸚鵡加 `DATA_FLAG_TAMED` | 需遊戲內確認 |

牛、豬、雞的氣候變種不是用上述資料表示，第一版不支援。

### 4.3 允許的生物

| 組別 | 內容 |
| --- | --- |
| 適合站立與走動 | `cat`、`fox`、`wolf`、`ocelot`、`rabbit`、`chicken`、`cow`、`mooshroom`、`pig`、`sheep`、`goat`、`panda`、`polar_bear`、`horse`、`donkey`、`mule`、`llama`、`camel`、`armadillo`、`sniffer`、`turtle`、`frog`、`villager`、`wandering_trader`、`iron_golem`、`snow_golem`、`copper_golem` |
| 只建議站定 | `parrot`、`allay`、`bee`、`axolotl`（飛行或水中動作，走動時不自然） |
| 不允許 | 其他全部，包含敵對生物、首領、投射物、載具、魚類，以及會開啟客戶端專用視窗的 `npc` |

清單放在 `Species`，增加項目只需一列資料與一次遊戲內確認。

### 4.4 自訂模型（第五階段）

角色包加 `model`（實體識別碼）與 `resource_pack/`。自訂實體必須在 `onLoad` 登記，核心在載入世界前就關閉登記，所以新增模型要完整重啟，`/reload` 不夠。

退回順序：模型未登記、資源包缺少或無效時，改用包內的 `entity`；沒有 `entity` 就用 `player` 加內建造型。伺服器無法得知個別玩家是否真的載入資源包，因此只能處理伺服器端查得出的缺漏；要避免玩家看不到，需由伺服器設定強制資源包。

### 4.5 共同實體規則

| 需求 | 做法 |
| --- | --- |
| 不存進世界 | `canSaveToStorage()` 回傳 `false`；核心存檔與卸載判斷都看這個值 |
| 不受傷 | 覆寫 `attack()` 回傳 `false`，不呼叫父類別 |
| 不被推動 | `setMotion()` 回傳 `false`、`noClip = true`、`canCollide()` 回傳 `false`、關閉 `DATA_FLAG_HAS_COLLISION` |
| 不執行原版每刻邏輯 | `onUpdate()` 只設 `justCreated = false`、呼叫 `updateMovement()` 並回傳 `false`；站定時每刻成本為零 |
| 不被生物清理移除 | `HumanNpc` 屬於 `EntityCreature`，覆寫 `hasCustomName()` 回傳 `true`，因為 tokaAnchor 會清掉沒有名稱的生物 |
| 不被 `/kill @e` 移除 | 該指令直接關閉實體但會先發事件，取消 NPC 的 `EntityDamageEvent` |
| 不被礦車、船載走 | 取消 NPC 的 `EntityVehicleEnterEvent`；第四階段的司機座椅除外 |
| 觸控裝置可點 | 實作 `EntityInteractable`，回傳 `use-text` |

`justCreated` 必須由我們清除：核心在它為 `true` 時不會更新跨區塊的可見玩家。關閉碰撞旗標後的外觀需遊戲內確認。

## 5. 點擊與選單

### 互動方式的定義

預設不開視窗，只有需要玩家選擇時才開。攻擊、右鍵與觸控按鈕走同一條流程。角色說的話一律是聊天訊息，只給點擊的玩家，帶角色名稱。

| 角色包寫了 | 點一下 |
| --- | --- |
| 只有 `greeting` | 說一句，清單隨機 |
| `click` | 直接執行動作，用台詞回覆結果 |
| `buttons`，可用的有兩個以上 | 開選單，`greeting` 為視窗內文 |
| `buttons`，可用的只有一個 | 直接執行該按鈕，不開視窗 |
| `buttons`，沒有可用的 | 說 `greeting`；沒寫時說 `closed` 的預設台詞 |
| `click` 與 `buttons` 都有 | 整包不載入 |

按鈕的作用：`action` 執行並用台詞回覆；`text` 一次說完，每項一則訊息；`buttons` 進入下一層，同樣依上表判斷。

動作本身要玩家填寫或確認時（商店、買票），可由提供的插件開視窗；tokaNPC 不另外加確認。

### 流程

1. 監聽 `PlayerInteractEntityEvent`，優先度 `LOW`、`ignoreCancelled = true`。目標是 NPC 就取消事件並依上表處理。
   - tokaProtect 隔離與 tokaTerrain 搬遷防護在 `LOWEST` 取消，會先擋下，隔離中的玩家開不了選單。
   - tokaLand 在 `NORMAL` 檢查領地互動權。先處理可讓所有玩家使用領地內的 NPC，也不會跳出無權限訊息。NPC 只能由管理員放置，不會繞過保護。
2. 攻擊 NPC 時，`attack()` 改發一個 `PlayerInteractEntityEvent`，走同一條檢查與處理流程。只處理 `ENTITY_ATTACK` 且攻擊者是玩家。
3. 同一玩家對 NPC 的點擊間隔至少 500 毫秒。
4. 有 `buttons` 時逐一檢查按鈕：權限、動作已註冊、必要參數齊全、`available` 為真。不符合就不顯示。
5. 玩家回覆時重新檢查：在線、同世界、距離 8 格內、NPC 仍存在、按鈕仍可用，才執行。
6. `click` 只檢查 `require`、`permission`、`when`，不看 `available`，由動作自己說明為何不能做。
7. 執行動作時捕捉例外與 `LinkageError`，說 `failed` 的台詞，後台同一原因只記一次。動作可能稍後才有結果，屆時玩家仍在線才說台詞；結果出來前同一玩家再點不會重複執行，最多等 10 秒。

選單以表單編號對應玩家的工作階段，離線、回覆或逾時 5 分鐘清除。

## 6. 動作 API

公開靜態方法放在 `dev.toka.npc.Main`，只用 JDK 與 Nukkit 型別。與 tokaSigns 不同，回呼使用 `java.util.function` 介面，呼叫端可以直接傳 lambda，不必建立 `Proxy`。

```java
/** API 版本，不相容的變更才加一。 */
public static final int API_VERSION = 1;

/**
 * 註冊動作。同一插件再次註冊會更新，其他插件已占用時丟出 IllegalStateException。
 * @param id        例如 "rewards.claim"，格式 [a-z][a-z0-9]{1,15}\.[a-z][a-z0-9_]{1,31}
 * @param required  必要參數名稱
 * @param optional  選用參數名稱
 * @param available 現在是否顯示；必須快速、不可讀寫檔案，可為 null
 * @param run       玩家按下時執行
 */
public static void registerAction(Plugin owner, String id, String name, String description,
        String[] required, String[] optional,
        BiPredicate<Player, Map<String, String>> available,
        BiFunction<Player, Map<String, String>, CompletionStage<Map<String, String>>> run);

public static void unregisterAction(Plugin owner, String id);

/** 註冊條件，規則與動作相同；test 必須快速、不可讀寫檔案。 */
public static void registerCondition(Plugin owner, String id, String description,
        String[] required, String[] optional, BiPredicate<Player, Map<String, String>> test);

/** 選用：檢查參數，回傳 null 表示正確，否則回傳原因。供 /npc pack check 使用。 */
public static void registerActionCheck(Plugin owner, String id, Function<Map<String, String>, String> check);

/** 已註冊的動作 ID。 */
public static List<String> actions();
```

- `run` 在主執行緒執行，回傳的結果可在任何執行緒完成，tokaNPC 會回到主執行緒處理：

  | 結果 | 意思 | tokaNPC |
  | --- | --- | --- |
  | 含 `result` 的 `Map` | 結果代碼與台詞的佔位符 | 說該代碼的台詞 |
  | `null` | 不必說話，例如玩家關閉確認視窗 | 不處理 |
  | 例外，或沒有 `result` | 故障 | 說 `failed` 的台詞，後台記一行 |

  代碼：`done` 成功、`used` 這一期已用過、`full` 放不下、`partial` 只給了一部分、`kept` 其他原因暫時發不出、`review` 需人工確認、`unmet` 條件未達成、`closed` 未開放、`failed` 失敗。提供者可自訂小寫代碼，角色包沒寫它的台詞時用 `failed` 的預設。

  台詞先從角色包該代碼中隨機取一則，再依語系檔的順序取第一則；佔位符沒有內容的台詞略過。`{player}` 由 tokaNPC 提供；`next` 為 ISO 8601 時刻時，依 `timezone` 顯示成「今天／明天 00:00」或日期。`done` 沒有可用的台詞時不說話，因此只開視窗的動作不會多話。

  扣款與發獎要等實際結果，不可在開啟確認視窗時就完成。立即有結果的動作回傳 `CompletableFuture.completedFuture(Map.of("result", "done"))`；只負責開視窗的動作，開啟即算成功。提供者不自行傳訊息，且仍要防止重複執行。
- 只能在主執行緒呼叫，插件未啟用時丟出 `IllegalStateException`，與 tokaSigns 相同。
- 傳給回呼的 `Map` 不可修改，另含 `npc.id`、`npc.pack`、`npc.world`、`npc.x`、`npc.y`、`npc.z`。
- 提供者停用時，由 `PluginDisableEvent` 自動移除其動作。
- 提供者在 `onEnable` 註冊一次，並監聽 `PluginEnableEvent`，在 tokaNPC 較晚啟用時補註冊。寫法比照 tokaPortal 的 `SignLink`。

```java
Class<?> api = Class.forName("dev.toka.npc.Main", true, npc.getClass().getClassLoader());
BiFunction<Player, Map<String, String>, CompletionStage<Map<String, String>>> run = (player, args) -> {
    openWindow(player);
    return CompletableFuture.completedFuture(Map.of("result", "done"));
};
api.getMethod("registerAction", Plugin.class, String.class, String.class, String.class,
        String[].class, String[].class, BiPredicate.class, BiFunction.class)
   .invoke(null, plugin, "shop.open", "開啟商店", "開啟商店視窗", new String[0], new String[0], null, run);
```

### 擴充方式

| 要增加 | 做法 | 改 tokaNPC 嗎 |
| --- | --- | --- |
| 新角色 | 新角色包 | 否 |
| 新業務、新前提 | 該插件註冊動作或條件 | 否 |
| 任務、統計等想知道誰點了誰 | 監聽公開事件 `NpcClickEvent`（可取消，含角色包與擺放編號） | 否 |
| 新生物外型 | `Species` 加一列 | 一列 |
| 新姿勢、新動畫 | `look` 的登記加一列 | 一列 |
| 讓插件主動要角色說話或播放動畫 | 公開方法加一個，以 `npc.id` 指定角色 | 是，只新增 |
| 新行為（跟隨、乘坐等） | 擺放資料 `behavior.type` 加一種 | 是 |

相容規則：API 只新增方法；角色包 `format` 只在舊欄位意義改變時加一；舊版 tokaNPC 遇到較新的 `format` 整包不載入。

### 各插件提供的動作

| 插件 | 動作 | 參數 | 接到的現有程式 |
| --- | --- | --- | --- |
| tokaRewards | `rewards.claim` | `activity` | `Handout.give(player, id)`，不開視窗；先補發上次沒發完的，再領新的 |
| | `rewards.activity` | `activity` | `Campaigns.activity(player, id, false)` |
| | `rewards.menu` | | `Campaigns.home(player)` |
| tokaShop | `shop.open` | | `Main.openWindow(player)`，需檢查 `tokashop.use` |
| | `shop.stall` | `stall` | `/shop visit` 的現有流程 |
| tokaPortal | `portal.point` | `point` | `Portal.toPoint(name, player)` |
| | `portal.region` | `region` | `Portal.toRegion(name, player)` |
| tokaRegions | `regions.household` | | `RegionWindow.desk(player)` |
| tokaTrain | `train.fare`、`train.ticket`、`train.run` | 見第三階段 | `Fares`、`Trains.run` |

每個動作自行檢查權限、餘額與冷卻。tokaNPC 不代替它們授權。

## 7. 資料儲存

`plugins/tokaNPC/` 內：

| 檔案 | 內容 |
| --- | --- |
| `config.yml` | 設定 |
| `npcs.yml` | 擺放資料 |
| `npcs/` | 角色包 |
| `pack-backups/` | 更新前備份 |
| `lang/` | 覆寫語系，選用 |

```yaml
format: 1             # 擺放檔格式，之後結構變動時據此轉換
npcs:
  baker-1:
    pack: baker
    pack-uuid: 0b0f0b52-6a0e-4a7e-9d5e-3a1f6c1c7a10
    world: chuklok
    x: 120.5
    y: 64.0
    z: -33.5
    yaw: 90.0
    hidden: false
    name: ''            # 選填，覆寫名稱
    when: {}            # 選填，出現時間（第 2.1 節）
    behavior:           # 第二階段；省略就是站定
      type: patrol
      mode: pingpong    # loop 或 pingpong
      speed: 2.0        # 每秒格數
      points: ['120.5,64.0,-33.5,5', '128.5,64.0,-33.5,0']   # x,y,z,停留秒數
```

- 擺放編號只用小寫英文、數字與連字號。客戶端遇到含大寫的指令清單會當機。
- 存檔比照 tokaTrain 的 `Routes`：先寫暫存檔再替換，外部改過時拒絕覆寫。讀取失敗保留記憶體內容。
- 角色包缺少時保留擺放、不生成，記一行警告；裝回後自動出現。
- tokaNPC 不保存玩家資料，領取紀錄在 tokaRewards，車票在 tokaTrain。

`config.yml`：

| 設定 | 預設 | 說明 |
| --- | --- | --- |
| `language` | `zh-TW` | 語系 |
| `timezone` | `Asia/Taipei` | 時間規則未寫時區時使用 |
| `max-npcs` | `100` | 擺放上限 |
| `look-radius` | `5` | 轉頭看玩家的距離 |
| `menu-distance` | `8` | 選單回覆時允許的距離 |
| `walk.enabled` | `true` | 是否允許走動（第二階段） |
| `walk.pause-radius` | `3` | 有人靠近時停下的距離（第二階段） |

## 8. 指令與權限

| 指令 | 說明 |
| --- | --- |
| `/npc` | 簡介與入口 |
| `/npc help [頁碼]` | 說明，每頁六項 |
| `/npc edit [編號]` | 管理與編輯視窗；潛行點角色也能開 |
| `/npc list [頁碼]`、`info <編號>` | 清單、單一資料與按鈕狀態 |
| `/npc place <角色包> [編號] [at <世界> <x> <y> <z> [面向]]` | 放在腳下並面向自己的方向，或放在指定位置；未填編號時自動編號 |
| `/npc move <編號> [at <世界> <x> <y> <z> [面向]]` | 移到腳下或指定位置，未填面向時不變 |
| `/npc turn <編號> [面向]` | 轉向自己目前面向的方向，或指定角度 |
| `/npc remove <編號> [confirm]` | 移除；未加 `confirm` 只提示 |
| `/npc show\|hide <編號>` | 顯示、隱藏 |
| `/npc name <編號> <名稱\|->` | 覆寫名稱，`-` 還原 |
| `/npc pack-set <編號> <角色包>` | 更換角色包 |
| `/npc time <編號> <開始\|-> <結束\|->` | 出現期間；星期與時段用管理視窗設定 |
| `/npc tp <編號>` | 前往 |
| `/npc pack list\|reload` | 列出、重新安裝與讀取 |
| `/npc pack check <角色包>` | 列出外型退回、缺少的動作與參數錯誤 |
| `/npc actions` | 已註冊的動作與參數 |
| `/npc path add <編號> [停留秒數]`、`back`、`clear`、`show`、`mode`、`speed` | 路點（第二階段） |
| `/npc reload`、`status` | 重讀設定、狀態 |

| 權限 | 預設 | 用途 |
| --- | --- | --- |
| `tokaNPC.use` | 所有人 | 點擊 NPC、`/npc`、`/npc help` |
| `tokaNPC.admin` | OP | 其他全部 |

所有子指令與參數都要可補全。規則：

- 角色包與擺放編號使用動態清單，全部小寫；清單為空時改用一般文字參數。
- 同一個 `CommandEnum` 名稱只能對應一組字詞，因此每種寫法各用不同名稱。
- 整份 `Map` 先建好再一次 `setCommandParameters`，之後對在線玩家 `sendCommandData()`。內容沒變就不重送。
- 後台可執行不需要位置的指令；`place`、`move` 加 `at`、`turn` 加角度後也可由後台執行。

## 9. 生命週期與效能

| 情況 | 處理 |
| --- | --- |
| 啟用 | 對已載入區塊生成 |
| 區塊載入 | 事件發生時區塊尚未初始化完成，下一刻再生成 |
| 區塊卸載 | 核心會關閉實體，不存檔 |
| 每 5 秒核對 | 擺放應出現、區塊已載入但實體已關閉時補回；`when` 也在此判斷 |
| 重複生成 | 每個擺放編號只對應一個實體，生成前先關閉舊的 |
| 停止、停用、`/reload` | `onDisable` 關閉全部實體、清除選單與工作。之後類別已更換，舊實體無法再辨識，因此不可省略 |
| 當機 | 實體從未存檔，重啟不會重複 |
| 世界卸載或缺少 | 保留擺放，世界載入後恢復 |
| 提供動作的插件缺席 | 按鈕隱藏；全部隱藏時說招呼語或「現在沒有開放」；`click` 說 `failed` 的台詞 |
| 角色包更新 | 重建使用該包的 NPC，位置不變 |
| 地形或區塊搬移 | 擺放座標不會跟著變，需用 `/npc move` |

- 不強制載入區塊。`setPosition` 會產生新區塊，移動前先確認目標區塊已載入。
- 轉頭每 5 刻檢查一次，只處理有可見玩家的 NPC，並面向最近的玩家。
- 皮膚每次對一位玩家顯示就重送：64×64 為 16 KiB，128×128 為 64 KiB（壓縮前）。建議使用 64×64，同一處避免放太多玩家造型。生物外型沒有這項成本。
- 例行工作正常時不寫後台訊息。

## 10. 風險與限制

| 項目 | 說明 |
| --- | --- |
| 玩家造型的客戶端顯示 | 核心送出皮膚後立即把 NPC 移出玩家清單，部分客戶端可能來不及套用。任務 A5 先確認；發生時改在插件內延後移除 |
| 動作 API 是長期約定 | 只新增方法，不改既有簽章 |
| tokaRewards 還沒有時段週期 | 只支援 `once` 與 `daily`，由 A14 的時段週期取代 |
| 領獎紀錄上限 | 每位玩家最多 10,000 筆且不自動刪除；每天一次可用約 27 年，每小時一次約 416 天 |
| 車資只作用於礦車列車 | `Fares` 只處理 `/cart` 的 `TrainCart`；`/train` 的車組目前免費，也沒有乘車券 |
| 沒有車站資料 | tokaTrain 的車站只是連續的充能鐵軌，沒有名稱或編號，不能依起訖站計價 |
| 改核心 | 目前規劃都不需要。若發現必須改，先徵求使用者同意 |

## 11. 待決定

以下都有建議值，任務依建議值進行，不會卡住。

1. **麵包領取時段**
   - 建議：早上 07:00–09:00、傍晚 17:00–19:00 各一次。這只是活動設定，隨時可改。
   - A14 完成前先用每天一次。
2. **檢票做法**
   - 建議：先做 NPC 招呼與查價（C1），維持上車自動扣款；再做向 NPC 買票、上車優先用票，沒票仍扣款（C2、C3）。
   - 強制沒票不能上車：等 C3 穩定後再加設定。
3. **車組是否收費**
   - 建議：維持免費，車票先只用於礦車列車。

## 12. 任務清單

標示 **[Opus]** 的較難，建議用 Opus；其餘可用較小的模型。每個插件任務都要通過 `build.ps1`（含單元測試），並確認 jar 內有 `internal/i18n`。部署與重啟須先取得使用者同意，遊戲內測試可累積數項一起做，項目見 `TESTING.md`。

### 第一階段：站定角色、選單、動作

**A1. 專案骨架**
- 檔案：tokaNPC 的 `pom.xml`、`build.ps1`、`plugin.yml`、`config.yml`、`lang/zh-TW.yml`、`lang/en-US.yml`、`Main`、`LICENSE`、`.gitignore`
- 內容：`/npc`、`/npc help`、`/npc reload`、`/npc status`，指令在程式內註冊
- 完成：建置成功；測試兩份語系檔的鍵一致；遊戲內 `/npc` 可補全
- 相依：無

**A2. 角色包格式**
- 檔案：`NpcPack`、`PackRegistry`、測試
- 內容：讀取第 3 節全部欄位；結構錯誤拒絕，外型錯誤只記錄
- 完成：測試涵蓋完整範例、最少欄位、每種錯誤、重複 `uuid`、`npc.` 參數、按鈕同時有 `action` 與 `text`
- 相依：A1

**A3. ZIP 安裝**
- 檔案：`PackInstaller`、測試（移植 tokaTrain 的 `PackInstaller` 與其測試）
- 完成：測試涵蓋新裝、升版、舊版略過、本機改過保留、`uuid` 衝突、路徑跳脫、超過上限、中途失敗還原
- 相依：A2

**A4. 皮膚與內建造型**
- 檔案：`SkinLoader`、`LookResolver`、`skins/default.png`、`tools/skin.py`、測試
- 內容：第 4.1 節；載入結果共用快取
- 完成：測試涵蓋未填、檔案不存在、非 PNG、63×64、64×32、64×64、128×128、超過 1 MiB、`slim`；每種結果的 `Skin.isValid()` 都為真，退回時恰好一行警告，未填時沒有警告
- 相依：A2

**A5. 玩家造型實體 [Opus]**
- 檔案：`NpcEntity`、`HumanNpc`
- 內容：第 4.5 節全部規則
- 遊戲內：內建造型、自訂皮膚、細手臂、手持物與名稱顯示正常；重新登入與走遠再回來仍正常；攻擊、爆炸、岩漿、推擠、礦車、`/kill @e`、tokaAnchor 生物清理都不影響；重啟後不殘留
- 完成：確認 `geometryData` 為 `{}` 是否可用，並把結論更新到第 4.1 節
- 相依：A4

**A6. 動物與生物實體**
- 檔案：`Species`、`CreatureNpc`、`LookResolver`、測試
- 排在第一階段的理由：直接繼承 `Entity`，不需處理皮膚與原版行為，難度低於 A5
- 完成：測試允許清單每一項都能反查到編號且寬高大於零、不允許的名稱退回 `player`
- 遊戲內：確認貓、狐狸、狼、羊、村民、馬的 `variant`、`color`、`baby`、`pose: sit`；拿小麥、骨頭、剪刀、染料、拴繩、鞍、命名牌、桶子點擊，物品不減少且不觸發原版行為；走遠再回來仍正常
- 完成後把有效的變種編號補進角色包說明，無效的選項從 `Species` 移除
- 相依：A5

**A7. 擺放存檔**
- 檔案：`PlacementStore`、測試
- 完成：測試涵蓋存讀一致、檔案損壞保留記憶體內容、外部修改拒絕覆寫、自動編號、大寫拒絕、缺少角色包仍保留
- 相依：A2

**A8. 生成與補回 [Opus]**
- 檔案：`Spawner`、`Gaze`
- 內容：第 9 節的生命週期、轉頭、出現期間
- 完成：把「哪些該出現」寫成純函式並測試
- 遊戲內：遠離再返回、重啟、`/reload`、世界卸載再載入後，每個編號恰好一個
- 相依：A5、A6、A7

**A9. 擺放指令與補全**
- 檔案：`NpcCommand`、`Completion`、語系檔
- 內容：第 8 節除 `admin`、`actions`、`pack check` 與 `path` 以外的指令
- 完成：測試所有補全字詞為小寫、同名清單內容一致；遊戲內逐一補全並執行；一般玩家不能使用管理指令
- 相依：A8

**A10. 動作與條件登記表、公開事件**
- 檔案：`ActionRegistry`、`Main` 的公開方法、測試
- 內容：第 6 節 API、`/npc actions`、`/npc pack check`
- 完成：測試涵蓋格式、重複占用、同插件更新、插件停用移除、缺少必要參數、回呼丟例外；以反射加 lambda 呼叫成功
- 相依：A2、A9

**A11. 點擊與選單 [Opus]**
- 檔案：`ClickListener`、`MenuController`
- 內容：第 5 節
- 完成：測試第 5 節定義表的每一列、按鈕過濾、點擊間隔、過期回覆
- 遊戲內：電腦與觸控裝置都能開啟；非成員在他人領地內可開；隔離中的玩家不能開；走遠後按按鈕無效；停用提供者後按鈕消失
- 相依：A8、A10

**A12. tokaRewards 動作**
- 檔案：tokaRewards 的新 `NpcLink`、`Handout`、`Campaigns`、`Main`、`plugin.yml` 的 `softdepend`、語系檔、測試
- 內容：`rewards.claim`、`rewards.activity`、`rewards.menu`；`available` 只檢查權限、活動存在與開放中，不查詢次數。活動的 `end` 留空表示無限期
- 完成：既有測試通過；沒有 tokaNPC 時啟動無警告；各種結果都有代碼；背包滿、連點、重啟後不遺失也不重複
- 相依：A10

**A13. 麵包師傅範例包**
- 檔案：`packs/baker/`（`npc.yml`、原創 `skin.png`）、`README.md` 的設定步驟、`tools/pack.ps1`（由 `build.ps1` 呼叫）產生 ZIP
- 伺服器設定（由管理員在 `/reward admin` 建立）：獎勵包 `bread`（`minecraft:bread`，數量自訂）；活動 `baker_bread`，`period: daily`、`limit: 1`、結束時間留空（無限期）
- 遊戲內：點一下就領到，沒有視窗；當天第二次說出下次時間；隔日可再領；背包滿時清出空位再點可補領；停用活動後說休息中
- 擺放：和治城主島西南角的麵包坊，座標確認後可由後台以 `/npc place baker baker-1 at …` 放置
- 相依：A3、A11、A12

**A14. 時間規則與時段領取 [Opus]**
- 檔案：`Schedule`（無相依的單一類別，tokaRewards 與 tokaNPC 各放一份相同原始碼與測試；tokaNPC 這一側已完成）；tokaRewards 的 `Catalog`、`CatalogStore`、`Campaigns` 編輯視窗、`docs/ACTIVITIES.md`
- 內容：第 2.1 節格式；活動 `period: window`；清除過期的時段計數；顯示下一個可領時間
- 完成：測試涵蓋時段邊界、跨午夜、星期、時區、重疊時段拒絕、舊活動設定不變
- 相依：A8、A12

**A15. 管理視窗**
- 檔案：`AdminWindow`、語系檔
- 內容：清單（每頁 8 筆、搜尋）、放置、移動、轉向、改名、隱藏、出現期間、移除確認、角色包檢查結果
- 完成：每次回覆重新檢查權限與資料是否已變更；所有動作與指令結果一致
- 相依：A9、A10

**A16. 其他插件的動作**（三個可分開做的小任務）
- A16a tokaShop：`shop.open`、`shop.stall`
- A16b tokaPortal：`portal.point`、`portal.region`
- A16c tokaRegions：`regions.household`
- 檔案：各插件的新 `NpcLink`、`Main`、`plugin.yml`、語系檔
- 完成：沒有 tokaNPC 時行為不變；無權限時按鈕隱藏；重載任一插件後按鈕恢復
- 相依：A10

**A17. 說明文件**
- 檔案：`README.md`、`docs/PACKS.md`（角色包製作）、`docs/API.md`
- 完成：依文件從零做出一個動物角色包並放置成功；不寫版本沿革
- 相依：A13、A15

### 第二階段之前：姿勢與反應

**P1. 姿勢**
- 檔案：`look` 的姿勢登記、`Appearance`、`LookResolver`、`NpcPack`、`EntityRules`、測試
- 內容：第 2.2 節 `pose` 清單、蹲與睡與坐、時間規則切換；換姿勢只更新實體資料，不重建角色
- 完成：解析與挑選有測試；遊戲內確認各姿勢與換回站立
- 相依：A8

**P2. 反應**
- 檔案：`look` 的動畫登記、`NpcPack`、新 `Reactor`、`MenuController`、`Main`、測試
- 內容：`reactions` 四種觸發、`play`、`say`、冷卻、`when` 與 `require`
- 完成：觸發與冷卻有測試；遊戲內確認只在該觸發時播放
- 相依：P1、A11

### 第二階段：走動

**B1. 路徑計算**
- 檔案：`WalkPath`、測試
- 內容：純計算；循環、來回、停留、速度、面向
- 完成：測試涵蓋單一路點、重複路點、上下坡、折返、長時間不累積誤差
- 相依：A7

**B2. 走動執行 [Opus]**
- 檔案：`Walker`、`Spawner`、`Gaze`
- 內容：與姿勢、反應的先後依第 2.2 節；走動中 `Gaze` 不轉回擺放面向；沒有可見玩家時暫停；前方區塊未載入時停住；有人靠近或開著選單時停下並看向他；補回時從最近的已載入路點開始
- 限制：只在路點間直線移動，不避開方塊；樓梯與坡道需在每次高低變化處設路點
- 遊戲內：玩家與動物造型的走路動作自然；跨區塊不消失、不重複；20 個同時走動時 TPS 無明顯變化
- 相依：A8、B1

**B3. 路點指令**
- 檔案：`NpcCommand`、`Completion`、`AdminWindow`、語系檔
- 內容：`/npc path` 全部子指令；`show` 以粒子顯示，只有自己看得到；相鄰路點上限 32 格
- 相依：B2

### 第三階段：車站

**C1. 查價與招呼**
- 檔案：tokaTrain 的新 `NpcLink`、`Main`、語系檔；範例包 `packs/conductor/`
- 內容：`train.fare` 顯示票價、餘額與是否免費；`train.run`（參數 `route`，選用 `cars`）讓 NPC 叫一班既有路線的礦車列車，沿用 `Trains.run` 的滿載與已有車判斷，並限制每位玩家的間隔
- 完成：費用與實際扣款一致；車組不顯示票價
- 相依：A11

**C2. 車票資料與購買 [Opus]**
- 檔案：tokaTrain 的新 `Tickets`、`NpcLink`、`config.yml`、語系檔、測試
- 內容：`train.ticket` 顯示價格並確認後購買，扣款與存檔都完成才回報 `done`，取消回報 `null`；車票以玩家 UUID 記張數與到期時間，不做成物品，避免複製與遺失；以 tokaEconomy 的 `withdrawOnce` 扣款，存檔失敗時用 `refundWithdrawalOnce` 退款
- 完成：測試涵蓋餘額不足、重複點擊、扣款後存檔失敗、重啟後仍在、到期
- 相依：C1

**C3. 上車驗票 [Opus]**
- 檔案：tokaTrain 的 `Fares`、`README.md`、測試
- 內容：`onBoard` 依序檢查免費權限、本列車已付、車票、扣款。只有上車成功才扣票，事件之後被取消時不扣
- 完成：同一列車只用一張；沒票時維持原本扣款
- 相依：C2

### 第四階段：司機

**D1. 臨時角色 API [Opus]**
- 檔案：tokaNPC 的 `Main`、`Spawner`、測試
- 內容：供其他插件依角色包建立不存檔、不列入擺放的角色，回傳 `Entity`：
  `createActor(Plugin owner, String pack, Position at, float yaw)`、`removeActor(Plugin owner, Entity actor)`
- 規則：與擺放分開記錄；編號為 `<插件>:<序號>`，點擊、選單與 `npc.id` 照常可用；區塊卸載後不補回，由擁有者檢查 `closed` 再建立；重讀角色包時不重建，因為擁有者持有原本的 `Entity`
- 完成：擁有者停用時自動移除；允許乘坐擁有者的座椅；不會被每 5 秒核對補回
- 相依：A8

**D2. 列車司機 [Opus]**
- 檔案：tokaTrain 的 `StandingCar`、`CarSeat`、新 `DriverActor`、`config.yml`
- 內容：車組由指令發車且駕駛座沒有玩家時，在駕駛座放一位司機；玩家坐上駕駛座、停靠或收回時移除
- 注意：`drive.manual` 由 `driver()` 是否為 null 決定。司機的座椅必須保持 `driver = false`，不可加入 `riders`，否則列車會改為手動並停住
- 完成：有無司機時的行駛、換端、併結、退回結果相同；角色包缺少或 tokaNPC 未安裝時照常無人駕駛
- 遊戲內：彎道、坡道時司機不脫離座位；玩家可隨時接手
- 相依：D1

### 第五階段：自訂模型

**E1. 模型與資源包 [Opus]**
- 檔案：`NpcPack`、`PackRegistry`、`LookResolver`、`Look`、`NpcEntity.create`、新 `ModelNpc`、`Main`（安裝與讀取角色包提前到 `onLoad`）、`docs/PACKS.md`、測試（資源包登記比照 tokaTrain 的 `TrainPacks.register` 與 `CarModel.register`）
- 內容：`onLoad` 登記實體與資源包；第 4.4 節的退回順序
- 完成：測試涵蓋未登記、缺資源包、資源包 `uuid` 重複；每種都退回可見外型並恰好一行警告；`/reload` 後新增的模型先退回並提示需重啟
- 相依：A6、A8

### 建議順序

A1 → A2 → A3、A4、A7 → A5 → A6 → A8 → A9 → A10 → A11 → A12 → A13，到此可在伺服器上領麵包（每天一次）。A1 至 A13 的程式與自動測試已完成，遊戲內確認未做。接著 A14、A15、A16、A17，再依需要進行 B、C、D、E。

目前程式狀態：A16、A17（製作說明併入 `docs/TUTORIAL.md`）、P1、P2、B、D1（改為 `placeRole` 等方法，見 `docs/API.md`）、E1 已有程式；C1 至 C3、D2 在 tokaTrain。A14 只完成 tokaNPC 的 `Schedule`，tokaRewards 的 `window` 未做；A15 的編輯視窗還沒有分頁與搜尋。遊戲內確認項目見 `TESTING.md` 與 `TODO.md`。
