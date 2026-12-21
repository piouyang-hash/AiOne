# 外部第三方服务（ExternalService，原 Demo 包）

> 本包名虽然叫 `Demo`，但里面装的不是测试代码，是两个独立的小业务功能。
> 待重构：正式改包名为 `ExternalService` 或 `ThirdPartyService`。

## 一、天行数据 API 接入

对应配置项（`application.properties`）：

```properties
tianapi.key=***
tianapi.game-url=https://apis.tianapi.com/game/index
tianapi.enmaxim-url=https://apis.tianapi.com/enmaxim/index
```

| 文件 | 作用 |
|---|---|
| `TianApiService` | 接口定义：游戏新闻、英语名言 |
| `TianApiServiceImpl` | 用 OkHttp 调用天行数据 API 的实现 |
| `TianApiResponse<T>` | 天行 API 统一返回壳（code/msg/result） |
| `TianApiResult<T>` | result 字段包装 |
| `TianGameNews` | 游戏新闻 DTO |
| `TianEnMaxim` | 英语名言 DTO |
| `controller/TianApiController` | HTTP 入口，前端调游戏新闻/英语名言走这里 |

## 二、二维码生成（ZXing）

对应 Maven 依赖：`com.google.zxing:core` + `javase`。

| 文件 | 作用 |
|---|---|
| `controller/QRCodeController` | 三个接口：<br>· `GET /qrcode/{content}` 生成任意内容二维码 PNG<br>· `GET /qrcode/login` 生成登录用临时 session 二维码<br>· `GET /qrcode/wifi` 生成 WiFi 连接二维码 |

## 重构建议

- [x] 包名 `Demo` → `ExternalService`
- [ ] `controller` 子包单独提出来
- [ ] QRCode 里硬编码的 WiFi 密码、SSID 抽到配置文件
