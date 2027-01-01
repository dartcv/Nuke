# 第二阶段真机测试

先完成 [第一阶段](testing-phase1.md) 的 A、B 两节。这一阶段的能力都经 MCP 调用，还没有在真实微信里运行过。

准备：在配置界面的「MCP」页开启服务，建一个有 `read` 和 `write` 作用域的令牌，电脑上执行 `adb forward tcp:<端口> tcp:<端口>`，然后让 AI 工具连上 `http://127.0.0.1:<端口>/mcp`。没有 AI 工具时用 curl：

```bash
curl -s http://127.0.0.1:<端口>/mcp -H "Authorization: Bearer <密钥>" -H "Content-Type: application/json" \
  -H "Accept: application/json, text/event-stream" -H "MCP-Protocol-Version: 2025-11-25" \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"contact_list_friends","arguments":{"limit":3}}}'
```

先看「诊断」页的「不可用的能力」：应该没有。有的话点开看原因，并导出诊断报告。

## A. 只读

| 工具 | 应该看到 |
|---|---|
| `account_get` | 自己的 `wxid` 和昵称 |
| `contact_list_friends` | 好友的备注名、昵称、头像网址；`total` 与微信通讯录底部的人数接近。没有公众号、文件传输助手和已拉黑的人 |
| `group_list` | 已加入的群，没有保存到通讯录的也在；退出过的群不在里面 |
| `protocol_proto_decode`，`{"bytes":"CAU="}` | `{"message":{"1":5}}` |

好友或群很多时，记下 `contact_list_friends` 用了多久。

## B. 会改变账号的

用小号或愿意配合的好友测。

1. `message_send` 发文字给好友，再发到群里：对方能收到，聊天界面里也出现这一条，返回里有 `msgId`。
2. `peer` 填一个不是好友的 `wxid`：返回 `NOT_FOUND`，什么也没有发出。
3. 断网后发一条：返回错误，不是成功。恢复网络后看微信有没有自己补发，把结果告诉我。

## C. 事件

给令牌打开「消息内容」，用 `events_poll` 轮询：

1. 好友和群里的人各发来文字、图片、表情一条，都只出现一次；文字的内容正确，其余是 `other`。
2. 群消息的 `senderUid` 是发言的人，文字里没有混进他的 `wxid`。
3. 自己发的消息、往上翻聊天记录加载出来的旧消息、公众号的推送都不出现。

## D. 原始请求（可选）

`protocol_cgi_send` 需要 `destructive` 作用域，并在 MCP 页单独允许。没有想发的请求就跳过。
