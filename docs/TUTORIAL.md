# tokaNPC 教學

由淺到深：先放出一個角色，再逐項認識功能，最後把它們組合起來。指令與欄位的速查表在 [README](../README.md)。

## 0. 先知道三件事

| 名稱 | 是什麼 | 改了之後 |
| --- | --- | --- |
| 角色包 | 一個資料夾，裡面的 `npc.yml` 決定長相、台詞、點了做什麼 | `/npc pack reload` |
| 擺放 | 某個角色包站在哪裡。同一個角色包可以擺很多個 | 用指令改會立即生效 |
| 動作 | 真正做事的部分，例如發獎勵，由其他插件提供 | `/npc actions` 查目前有哪些 |

需要 `tokaNPC.admin`（預設 OP）才能管理。後台也能下指令，只是要用 `at <世界> <x> <y> <z>` 指定位置。

## 1. 第一個角色：只會打招呼

1. 在 `plugins/tokaNPC/npcs/` 建立資料夾 `greeter`。
2. 產生一組自己的 UUID（PowerShell）：

   ```powershell
   [guid]::NewGuid().ToString()
   ```

3. 在資料夾內建立 `npc.yml`：

   ```yaml
   id: greeter
   uuid: 11111111-1111-4111-8111-111111111111
   version: 1.0.0
   format: 1
   name: §a接待員
   greeting:
     - 歡迎光臨！
     - 今天也辛苦了。
   ```

   `id` 要和資料夾同名；`uuid` 換成上一步的值，之後不再更改。
4. 執行 `/npc pack reload`，再執行 `/npc pack check greeter`。
5. 站到要擺的位置、面向要它看的方向，執行 `/npc place greeter`。

點一下（左鍵、右鍵或觸控按鈕），它會隨機說一句，只有您看得到。

`name` 是名字，`title` 是稱號。頭頂和聊天都照玩家的樣子顯示 `[稱號-名字]`（沒有稱號時是 `[名字]`），格式直接取自 tokaDisplay 的 `nametag.format` 和 tokaProfiles 的 `nametag.title-suffix`，沒裝時用相同的預設。顏色是角色專用的 `config.yml` `name-colour`（預設 `§f`，不和任何遊戲模式顏色重複）；`title`、`name` 和 `/npc name` 取的名字可以自己寫色碼覆蓋。改完用 `/npc reload`：

```yaml
title: 麵包師
name: 麥麥
```

## 2. 擺放與管理

下面以 `greeter-1` 為例（`place` 自動取的編號；也可以自己取：`/npc place greeter door`）。

| 想做的事 | 指令 |
| --- | --- |
| 看全部、看一個的狀態 | `/npc list`、`/npc info greeter-1` |
| 搬到腳下 | `/npc move greeter-1` |
| 搬到指定位置 | `/npc move greeter-1 at world 100 64 200 90` |
| 轉向（省略角度＝和自己看的方向相同） | `/npc turn greeter-1 180` |
| 暫時收起、放回 | `/npc hide greeter-1`、`/npc show greeter-1` |
| 這一個改名、還原 | `/npc name greeter-1 §b大門接待`、`/npc name greeter-1 -` |
| 換成另一個角色包 | `/npc pack-set greeter-1 baker` |
| 限定期間 | `/npc time greeter-1 2027-01-01 2027-01-08`，`-` 表示不限 |
| 傳送過去 | `/npc tp greeter-1` |
| 移除 | `/npc remove greeter-1 confirm` |

面向角度：0 南、90 西、180 北、270 東。`at` 的 x、z 寫整數時站在方塊中央；玩家可以用 `~`。

角色打不死、推不動，區塊沒人時顯示「等待區塊載入」，走近就出現。放在別人的領地裡，其他玩家仍然點得到。

### 2.0 巡邏路線

站到每一個要經過的位置，依序加入：

```
/npc path 編號 add 3     # 走到這裡停 3 秒
/npc path 編號 list      # 查看
/npc path 編號 undo      # 拿掉最後一點
/npc path 編號 clear confirm   # 全部清除
```

角色從擺放處出發，依序走過各點再回來，每秒約 1.5 格。點和點之間走直線，不繞路：遇到方塊會停在前面；有樓梯或轉角就在那裡多加一點。`add` 時會檢查新的一段和回家的路，可能走不過去就提醒。玩家靠近 2.5 格內、坐下或睡覺、附近沒有人看得到時停住。

用 `/npc move` 或編輯視窗搬動角色時，整條路線跟著平移；搬到另一個世界時，路線會清除，要重新設定。兩種情況都會說明。

### 2.1 編輯視窗

不想記指令時：

- `/npc edit`：角色清單，也可以在腳下放置新角色。
- `/npc edit greeter-1`，或**潛行時點角色**：直接調整這一個。由其他插件管理的角色只會顯示是哪個插件的。

視窗可以做：移到我這裡（會先問一次）、轉向我站的位置、顯示或隱藏、改名稱、出現期間、換角色包、檢查狀態、傳送、移除（會再問一次）。視窗做的事和指令完全相同，結果一樣顯示在聊天室。角色包的內容（外型、台詞、按鈕）仍在 `npc.yml` 修改。

### 2.2 權限

| 權限 | 預設 | 能做什麼 |
| --- | --- | --- |
| `tokaNPC.use` | 所有人 | 點角色、`/npc`、`/npc help` |
| `tokaNPC.admin` | OP | 所有管理指令、編輯視窗、潛行點角色編輯 |

- 一般玩家的指令補全只會看到 `help`；潛行點角色對他們就是一般的點擊。
- 視窗開著時權限被收回，按下去不會生效。
- 要讓某個群組管理角色，在權限插件給它 `tokaNPC.admin`。
- 個別按鈕可用 `permission` 限制（5.1 節）；動作本身的權限由提供動作的插件檢查。

## 3. 外型

### 3.1 玩家造型

```yaml
id: guard
uuid: 22222222-2222-4222-8222-222222222222
version: 1.0.0
format: 1
name: §9守衛
skin: skin.png          # 放在同一個資料夾，64×64 或 128×128；省略用內建造型
arms: slim              # wide（預設）或 slim
hand: minecraft:iron_sword
armor:
  head: minecraft:iron_helmet
  chest: minecraft:iron_chestplate
scale: 1.1              # 0.25–3.0
name-visible: look      # always、look（看著才顯示）、never
look-at-player: false   # 不轉頭
use-text: 盤查          # 手機互動按鈕的文字
greeting: 請出示車票。
```

`skin.png` 要自己畫或有授權使用。`tools/baker_skin.py` 是用程式畫造型的範例。

### 3.2 生物造型

```yaml
id: station_cat
uuid: 33333333-3333-4333-8333-333333333333
version: 1.0.0
format: 1
name: §e站長貓
entity: cat
pose: sit
variant: 3
color: 14
greeting: [喵。, 呼嚕呼嚕……]
```

| 欄位 | 可用的生物 |
| --- | --- |
| `pose: sit` | 貓、狐狸、狼、熊貓、鸚鵡 |
| `baby: true` | 多數動物與村民 |
| `variant` | 貓、狐狸、兔子、哞菇、馬、羊駝、青蛙、村民、鸚鵡、美西螈 |
| `color`（0–15） | 貓、狼、羊（項圈或羊毛顏色） |

生物不能用 `skin`、`arms`、`hand`、`armor`。寫了不支援的選項，角色照常出現，`/npc pack check` 會列出哪一項沒有作用。

### 3.3 姿勢

```yaml
pose:
  - {name: sleep, when: {times: ['22:00-06:00']}}
  - stand
```

`stand`、`sit`、`sneak`、`sleep`；寫一個名稱，或一份清單取第一條時間符合的。`sit` 只用於支援的生物；睡著時不轉頭也不走動。各外型的實際樣子請進遊戲確認。

### 3.4 自訂模型

```text
robot/
├── npc.yml            # model: toka:robot
└── resource_pack/     # manifest.json、entity、models、textures
```

`model` 是資源包裡客戶端實體的識別碼。模型只能在伺服器啟動時登記：把 ZIP 放進 `npcs/` 後完整重啟一次（`/reload` 不夠），啟動時會先安裝再登記。沒登記或缺資源包時顯示 `entity` 指定的一般外型。

`/npc pack check <角色包>` 會說明模型為什麼沒有顯示：還沒登記、資源包讀不出來、識別碼已由其他插件使用，或資源包在啟動後變更過、要再重啟一次。

`resource_pack` 會送給**每一位**進入伺服器的玩家，請只安裝可信任來源的 ZIP。玩家要收得到資源包，建議在伺服器設定強制資源包。

## 4. 點了做什麼

依角色包寫了什麼決定，預設不開視窗：

| 寫了 | 點一下 |
| --- | --- |
| `greeting` | 說一句話 |
| `click` | 直接做一件事，用台詞回覆 |
| `buttons` | 可用的有兩個以上才開選單；只有一個就直接執行；沒有就說 `greeting` |

`click` 和 `buttons` 只能擇一。

### 4.1 直接做一件事

需要提供動作的插件。tokaRewards 提供：

| 動作 | 參數 | 效果 |
| --- | --- | --- |
| `rewards.claim` | `activity` | 直接發放，角色說結果 |
| `rewards.activity` | `activity` | 開活動內容視窗 |
| `rewards.menu` | 無 | 開獎勵首頁 |

```yaml
click:
  action: rewards.claim
  args: {activity: baker_bread}
```

完整流程見第 6.1 節。

### 4.2 台詞依結果分開寫

```yaml
click:
  action: rewards.claim
  args: {activity: baker_bread}
  reply:
    done:
      - 剛出爐的，{amount} 個給你。
      - "{player}，今天這 {amount} 個趁熱吃。"
    used: 今天的份拿過了，{next} 過後再來。
    full: 背包滿了，清出 {slots} 格再找我。
```

- 清單每次隨機挑一句。沒寫的結果用內建台詞。
- `{player}` 隨時可用；`{amount}`、`{next}` 等由動作提供，清單見 tokaRewards 的 `docs/ACTIVITIES.md`。
- 某句用到的佔位符這次沒有值，那一句會略過。
- 以 `{` 開頭的句子要加引號。
- 佔位符只在 `reply` 有效；`greeting` 與 `text` 原樣顯示。
- 顏色碼 `§` 可以直接寫在台詞裡。

### 4.3 選單、導覽與子選單

```yaml
id: guide
uuid: 44444444-4444-4444-8444-444444444444
version: 1.0.0
format: 1
name: §d導覽員
greeting: 想知道什麼？
buttons:
  - label: 怎麼搭車
    text:
      - 到月台看告示牌，上面寫著下一班車。
      - 車停好、車門開了就能上車。
  - label: 去哪裡逛
    buttons:
      - label: 麵包店
        text: 主島西南角，每天有剛出爐的麵包。
      - label: 車站
        text: 沿著大路往東走。
  - label: 領取獎勵
    action: rewards.menu
```

- 每個按鈕在 `action`、`text`、`buttons` 中恰好填一項。
- `text` 在聊天室一次說完，一項一則。
- 每層最多 16 個按鈕，最多三層。
- `icon: textures/items/bread` 可以在按鈕旁放圖示（客戶端材質路徑）。
- 選單開著超過 5 分鐘，或走到 8 格外，再按會要求重新點角色。

### 4.4 自己會做的事：招呼與揮手

`reactions` 讓角色不用點也有反應。

```yaml
reactions:
  - on: near        # 玩家走近時；click 點擊時；idle 閒著時；success、refused 動作結束時
    play: wave      # wave 揮手、clap 拍手、swing 揮一下手臂、spin 起來走幾步；可省略
    sound: mob.cat.meow   # 原版音效，只給那位玩家聽；可省略
    say: [早啊！, 來聞香一下！]   # 只給那位玩家；可省略
    cooldown: 120   # 同一位玩家隔幾秒才會再觸發
```

- `play`、`sound`、`say` 至少寫一個。`wave`、`clap`、`swing` 只適用玩家造型，`spin` 都可以。
- 同一種觸發由上往下，只做第一條成立的；`chance` 是成立的百分比（預設 100），可做出「偶爾才爆料」；沒抽中也開始計算 `cooldown`，連續點擊不會提高機會。
- `click` 的反應說了話時，這次點擊就不再說 `greeting`。
- `idle` 沒有對象，只能用 `play`，`cooldown` 是大約間隔（至少 5 秒，前後浮動一半），附近有人看得到才動。
- `spin` 往有空位的方向走幾步再走回原位，坐著的會先站起來、回來後坐下。方向隨機，最遠 1.5 格，空間窄就走近一點；走之前檢查路上有沒有方塊、腳下有沒有地面，四周都不行才不走。
- `sound` 是原版音效名稱，例如 `mob.cat.meow`、`mob.wolf.bark`、`mob.cow.say`、`mob.chicken.say`；名稱打錯時只會沒有聲音。
- 「走近」的距離是 `config.yml` 的 `look-radius`；離開超過再多 2 格才算走掉。
- 可加 `when` 限定時段（寫法見 5.2）、`permission`、`require`（條件由其他插件提供，見 5.4）。
- `success` 是動作完成或部分完成，`refused` 是其他結果；插件自己的事件寫成 `插件.事件`，例如 `train.arrive`。
- 寫錯的那一條會略過，`/npc pack check <角色包>` 會指出第幾條，也會列出 `require` 的條件沒有註冊、因此不會發生的反應。
- 揮手是遊戲內建的表情，客戶端能否在自訂外型上演出請進遊戲確認；不動時改用 `swing`。

## 5. 進階：誰、什麼時候看得到

### 5.1 權限

```yaml
buttons:
  - label: 一般說明
    text: 歡迎。
  - label: 工作人員須知
    permission: toka.staff
    text: 值班表在後台。
```

沒有權限的玩家看不到第二個按鈕；對他來說只剩一個按鈕，所以點一下直接聽到「歡迎。」，有權限的人才看到選單。

### 5.2 時間

```yaml
buttons:
  - label: 聖誕祝福
    when:
      from: '2026-12-24'
      until: '2026-12-27'
    text: 聖誕快樂！
  - label: 宵夜時段
    when:
      days: [fri, sat]
      times: ['22:00-02:00']
    text: 週末宵夜開張啦。
  - label: 店面介紹
    text: 我們每天現烤。
```

- `from` 含當天，`until` 不含；可寫到時間，如 `2026-12-24T18:00`。
- `22:00-02:00` 跨午夜，算開始那一天：週六 01:00 屬於週五。
- 時區預設用 `config.yml` 的 `timezone`，也可在 `when` 裡寫 `zone`。
- `when`、`permission` 也能用在 `click`；不符合時角色說 `closed` 的台詞。

### 5.3 整個角色限時出現

日期用指令；星期與時段改 `npcs.yml` 後執行 `/npc reload`：

```yaml
format: 1
npcs:
  night-baker:
    # …其他欄位由指令產生，保留原樣
    when:
      days: [fri, sat]
      times: ['22:00-02:00']
```

### 5.4 條件 `require`

格式是 `require: [{id: 插件.條件, args: {...}}]`，全部成立才顯示。條件要由其他插件註冊；目前 toka 插件**還沒有註冊任何條件**，寫了按鈕會一直隱藏。用 `/npc actions` 查現有清單。

## 6. 組合範例

### 6.1 每日麵包師傅

1. 手持麵包執行 `/reward packitem bread 1` 並確認，建立獎勵包。要隨機 3–6 個，在 `/reward admin` 的「修改數量」填 `3-6`。
2. `/reward admin` → 建立活動：

   | 欄位 | 值 |
   | --- | --- |
   | 活動 ID | `baker_bread` |
   | 獎勵包 | `bread` |
   | 開放活動 | 開 |
   | 開始時間 | 現在或更早 |
   | 結束時間 | 清空（無限期） |
   | 領取週期 | 每日 |
   | 每人每期次數 | 1 |

3. 在本專案執行 `tools/pack.ps1`，把 `output/baker-<版本>.zip` 放進 `plugins/tokaNPC/npcs/`。
4. `/npc pack reload`、`/npc pack check baker`（點擊執行應為正常）。
5. `/npc place baker`。

背包滿時麵包先留著，清出空位再點一下就補發。

### 6.2 節慶限定角色

活動和角色各設期間：活動控制能不能領，擺放控制人在不在。

1. 獎勵端建立活動 `newyear_gift`：只能領一次、設好開始與結束時間。
2. 角色包：

   ```yaml
   id: newyear
   uuid: 55555555-5555-4555-8555-555555555555
   version: 1.0.0
   format: 1
   name: §c年獸大使
   entity: fox
   pose: sit
   click:
     action: rewards.claim
     args: {activity: newyear_gift}
     reply:
       done: 新年快樂！{items} 收好喔。
       used: 紅包領過啦，明年再來！
       closed: 還沒過年呢。
   ```

3. `/npc place newyear`，再 `/npc time newyear-1 2027-02-05 2027-02-12`。

### 6.3 平日與假日不同的服務台

同一個角色，依時間給不同內容。任何時刻只有一個按鈕可用，所以玩家點一下就有結果，不必選：

```yaml
id: counter
uuid: 66666666-6666-4666-8666-666666666666
version: 1.0.0
format: 1
name: §b服務台
buttons:
  - label: 平日
    when: {days: [mon, tue, wed, thu, fri]}
    action: rewards.claim
    args: {activity: weekday_snack}
  - label: 假日
    when: {days: [sat, sun]}
    action: rewards.claim
    args: {activity: weekend_snack}
```

兩個按鈕可以各寫自己的 `reply` 台詞。

### 6.4 輪班：兩個角色同一個位置

日班和夜班各做一個角色包，放在同一點，各自限定時段：

```yaml
format: 1
npcs:
  day-guard:
    # …其他欄位保留
    when: {times: ['06:00-18:00']}
  night-guard:
    when: {times: ['18:00-06:00']}
```

### 6.5 一套角色包，擺很多個

`greeter` 擺在三個入口，各自改名：

```text
/npc place greeter east
/npc name east 東門接待
/npc place greeter west
/npc name west 西門接待
```

之後改角色包的台詞，三個一起更新。

## 7. 發佈與更新角色包

- ZIP 裡要有一個與 `id` 同名的資料夾；檔名只用英文、數字、`_ . - /`。
- `version` 較新才會更新，舊版備份到 `pack-backups/`。
- 直接在伺服器上改過的角色包不會被 ZIP 覆蓋。要改回用 ZIP 管理，先把該資料夾移走。
- `uuid` 是角色包的身分，同一個角色包各版本保持不變，不同角色包不能重複。

## 8. 排除問題

| 現象 | 檢查 |
| --- | --- |
| 角色沒出現 | `/npc info <編號>` 的狀態：已隱藏、不在時間內、缺角色包、等待區塊載入 |
| 按鈕不見了 | `/npc pack check <角色包>`：動作或條件未註冊、欄位拼錯、時間或權限不符 |
| `pack reload` 沒有更新 | 版本沒加、伺服器上改過、UUID 重複；指令的回覆與後台會說明原因 |
| 點了沒反應 | 沒有 `tokaNPC.use`、旁觀模式、點太快（半秒內），或上一個動作還沒結束 |
| 造型是遊戲內建角色 | `skin.png` 尺寸須為 64×64 或 128×128，看 `pack check` 的提示 |
| 說 `npcs.yml` 內容有錯誤 | 照訊息的行號修正，再 `/npc reload`；修正前不會存檔，也不會蓋掉檔案 |
| 改了 `npcs.yml` 後指令失敗 | 先 `/npc reload`；插件不覆蓋手動改過、尚未重讀的檔案 |
