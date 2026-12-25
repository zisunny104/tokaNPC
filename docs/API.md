# 插件串接

所有方法都是 `dev.toka.npc.Main` 的公開靜態方法，只用 JDK 與 Nukkit 型別，可直接呼叫或用反射呼叫。只能在主執行緒使用；tokaNPC 沒有啟用時丟出 `IllegalStateException`。在自己的 `plugin.yml` 加 `softdepend: [tokaNPC]`，並監聽 `PluginEnableEvent`，在 tokaNPC 較晚啟用時補做一次。

## 兩種角色

| | 管理員擺放的 | 插件擁有的 |
| --- | --- | --- |
| 設定在哪 | tokaNPC（角色包與 `/npc`） | 擁有它的插件 |
| `npc.id` | 擺放編號，如 `baker-1` | `插件名小寫:鍵`，如 `tokatrain:north-guard` |
| 保存 | `npcs.yml` | 不保存，插件啟用時重新放 |
| 移除 | `/npc remove` | `removeRole`，或插件停用時自動移除 |

## 插件擁有的角色

| 方法 | 作用 |
| --- | --- |
| `placeRole(plugin, key, pack, location, overrides)` | 放置或取代；回傳 `npc.id` |
| `moveRole(plugin, key, location)` | 移動，保留其他設定。坐著時留在座位上，只改變它下次出現的原位；目的地的區塊沒有載入時先消失，載入後在那裡出現 |
| `removeRole(plugin, key)` | 移除 |
| `roleEntity(plugin, key)` | 目前的實體，例如讓它坐上座位；不在時為 `null` |
| `watchRoles(plugin, watcher)` | 角色出現或消失時通知，見下 |

`pack` 決定外型，以及沒有覆蓋的欄位。`overrides` 可用 `npc.yml` 的 `title`、`name`、`name-visible`、`look-at-player`、`greeting`、`use-text`、`click`、`buttons`、`reactions`；給了 `click` 或 `buttons` 時，角色包的兩者都不使用。欄位名稱、內容或其中任何一項寫錯（例如看不懂的按鈕欄位、這個外型做不到的反應）時丟出 `IllegalArgumentException`，不會默默略過。

管理員用 `/npc list`、`info`、`tp` 可以查看這些角色，也會在缺少角色包時看到原因；其他指令與潛行點擊只回答由哪個插件管理。

### 出現與消失

角色在不在，看它**目前所在**的區塊：坐車或走遠後，原位的區塊卸載也不受影響。目前的區塊卸載、或它坐的車消失時，角色先下車再關閉；原位的區塊載入時，會在原位以新的實體出現，座位要由擁有它的插件重新安排：

```java
// 在 placeRole 之前呼叫一次；watcher 是 BiConsumer<String, Entity>
Main.watchRoles(this, (key, entity) -> {
    if (entity != null && key.equals("driver")) car.mountEntity(entity);
});
```

- 收到的是鍵與新的實體；`null` 表示目前不在。`placeRole`、`removeRole`、`/npc reload` 也會通知。
- 在主執行緒呼叫。每個插件一個，再次呼叫會取代，傳 `null` 取消；插件停用時自動取消，tokaNPC 停用時不通知。

### 範例

```java
Main.placeRole(this, "north-guard", "guard", location, Map.of(
    "title", "列車長", "name", "阿明",
    "click", Map.of("action", "train.fare")));
```

## 對任何角色

| 方法 | 作用 |
| --- | --- |
| `say(npcId, player, line)` | 以角色名義對一位玩家說話 |
| `react(npcId, player, event)` | 觸發角色包裡 `on: <event>` 的反應，例如 `train.arrive` |

回傳 `false` 表示角色目前不在。

## 動作、條件與事件

- `registerAction`、`registerCondition`、`registerActionCheck`：角色包的按鈕與 `require` 使用，簽名與結果代碼見 [README](../README.md)。
- `NpcClickEvent`：玩家點角色時送出，可取消，含 `npc.id`、角色包與實體。
