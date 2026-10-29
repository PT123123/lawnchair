# 平板网格锚点（Compact Tablet）

改的文件：`lawnchair/res/xml/device_profiles.xml` —— 在 `6_by_5` 这个 grid-option 里加了一个 display-option
`launcher:name="Compact Tablet"`，`minWidthDps/minHeightDps = 600/600`。

## 为什么要加

`InvariantDeviceProfile.invDistWeightedInterpolate()`（`src/com/android/launcher3/InvariantDeviceProfile.java:964`）
给设备挑显示档时，用的匹配坐标是**所有支持旋转下的最小宽高的交集**：平板不做转置
（`!isTablet && bounds.isLandscape()` 那条分支只对手机生效），所以 16:10 的平板拿到的是
`(min(w,h), min(w,h))`，是个正方形点。

拯救者 Y700（***REMOVED***，1600x2560px @400dpi → 640x1024dp）的匹配点是 **(640, 640)dp**。
上游在 `6_by_5` 里只有 `Tablet` 一档（900x820dp），距离 316dp；K=3 最近邻、`weight = 1e5 / d^5`，
没有别的档来抢，于是 8~9 寸 16:10 平板直接吃 11 寸平板的 cell/icon 指标。

加了 600x600 这一档之后，`Compact Tablet` 距离 56.6dp，权重占比 99.98%，实际就等于单档命中。
11 寸以上不受影响：`(1000, 750)` 匹配点离 `Tablet` 更近，`Compact Tablet` 权重 0.19%。

## 装机实测（***REMOVED*** / Android 15 / 1600x2560@400dpi）

读回通道是 `adb shell dumpsys activity top`，在 Lawnchair 那个 `Local Activity State` 段落里会打整份
`DeviceProfile`，含 px 和 dp 两列。

| | 竖屏 | 横屏 |
|---|---|---|
| `minCellSize` | 100.0 x 100.0 dp | 110.0 x 96.0 dp |
| `cellWidthPx x cellHeightPx` | 215 x 215 (86 x 86dp) | 255 x 222 (102 x 88.8dp) |
| `iconSizePx` | 140 (56dp) | 140 (56dp) |
| `inv.numColumns x numRows` | 6 x 5 | 6 x 5 |
| `numShownHotseatIcons` | 6 | 6 |

`iconSizePx = 140px` 就是锚点里的 `iconImageSize="56"`，`Tablet` 档给的是 60dp/150px，所以能确认命中的是
`Compact Tablet` 这一档。

对照组（**推算，未实测**）：`6_by_5` 里只剩 `Tablet` 一档时 `invDistWeightedInterpolate` 会原样返回它，
即 minCell 102x120dp、icon 60dp、`borderSpace (16, 64)`。

另外两条落盘证据：
- `shared_prefs/com.android.launcher3.prefs.xml` → `idp_grid_name=6_by_5`
- `files/log-2` → `IDP After initGrid: ... LauncherPrefs GRID_NAME:6_by_5, LauncherPrefs DB_FILE:launcher_5_6_6.db`

## 已知没解决 / 别误会

- 竖屏 `workspacePadding.top=306px` 而 `bottom=899px`，dock 上方会留一大条空带。这是 scalable 6x5 的固有
  行为（cell 宽度被 640dp 的屏宽卡住，行数不变就填不满高度），要变密应该用设置里的行数滑条，不是改这里的
  cell 指标。
- ZUI 上如果 Lawnchair 不是当前默认桌面，`LoaderTask` 会抛
  `SecurityException: Caller can't access shortcut information`（静态快捷方式拉不到），设为默认后消失。
- Android 15 上 QuickSwitch 需要 root，这台没 root，最近任务仍归 `com.zui.launcher`。
- `iconSizeLandscape` 没写，走 `getFloat(..., iconSizes[INDEX_DEFAULT])` 的回退，等于 56dp，不是 0。
