# Online Paint

Android Socket 多人即時畫布(IOT & Social Robot 課程加分題)。
一個 Server App + 多個 Client App,所有人畫在同一張畫布上,Server 可管理使用者。

## 專案結構
| Module | 角色 | 說明 |
|---|---|---|
| `app` | Server | 接受多個 Client、保存所有線條(唯一真相)、指派顏色、使用者管理 |
| `client` | Client | 輸入名稱/IP/Port 後進入畫布;畫圖、橡皮擦、撤銷、清除 |

兩個 Module 各有一份 `DrawView` / `Stroke`(沒有共用 library module),修改時需同步。

## 功能
**Client**
- 畫圖(顏色由 Server 指派,每位使用者不同)
- Eraser:碰到「自己的」線即刪除整筆(不能擦別人的)
- Undo:刪除自己最後畫的一筆
- Clear:清除自己畫的全部
- 通知欄:有人加入/離開、Server 清除畫布
- Leave、連不上或被踢/Server 關閉時 Toast 並回第一頁

**Server**
- 即時顯示所有人的畫布
- 使用者列表(名稱、IP、顏色),可對單一使用者 **Clear**(清除其線條)或 **Kick**(踢出)
- **Clear all**:清空畫布
- 使用者離開時,其線條自動清除
- 後加入的 Client 會收到目前畫布快照

## 通訊協議
一行一個 JSON(`readLine()`)。座標為 0~1 的正規化值,不同螢幕大小可對齊。

| 方向 | type | 欄位 |
|---|---|---|
| C→S | `join` | name |
| C→S | `draw` | id, phase(`down`/`move`/`up`), x, y |
| C→S | `undo` / `clear_mine` | — |
| C→S | `erase` | id |
| S→C | `welcome` | userId, color, strokes(快照) |
| S→C | `draw` | 同上 + owner, color(轉發給其他人) |
| S→C | `remove_stroke` | id(Erase 僅限 owner 本人) |
| S→C | `remove_user_strokes` | owner |
| S→C | `clear_all` | — |
| S→C | `notice` | text |
| S→C | `kicked` | — |

Server 為唯一真相:Undo/Erase/Clear 都由 Server 決定後廣播(含發起者),Client 收到後才真正刪除。

## 執行方式(模擬器)
1. 啟動模擬器(一次一台,等進入桌面再開下一台):一台 Server,其餘 Client
2. `adb devices`、`adb -s <id> emu avd name` 確認哪個 id 是 Server
3. Run `app` 到 Server 模擬器,輸入 Server 名稱 → Start
4. 設定轉接(id 為 Server 那台):
   ```
   adb -s <server-id> forward tcp:8080 tcp:8080
   ```
5. Run `client` 到 Client 模擬器,輸入名稱、IP `10.0.2.2`、Port `8080` → Connect

> `10.0.2.2` 是模擬器對宿主電腦的固定位址。adb 或模擬器重啟後 forward 會消失,需重設。

## 版本紀錄
| 版本 | 內容 |
|---|---|
| v0.6 | 橡皮擦只能擦除自己的筆跡(Client 命中判斷與 Server 驗證都限制 owner) |
| v0.5 | Server 管理(Clear / Kick / Clear all);Client 工具(Undo / Eraser / Clear)、通知欄 |
| v0.3 | 多人顏色、加入快照、離開自動清除線條 |
| v0.2 | JSON 通訊協議、Server 保存線條、多 Client 同步 |
| v0.1 | 本機畫圖(DrawView / Stroke) |
| v0.0 | 專案骨架、Server/Client 連線與進出紀錄 |

## 開發環境
- Android Studio、Java 11、`minSdk` 25
