# 15 功能列表

现有 191 个功能，默认都关闭。它们按微信 8.0.81 编写；哪些还没有在真机上确认，见各阶段的真机测试清单。后两列是旧版 Nuke 与 [WeKit](https://github.com/Ujhhgtg/WeKit)（`dev` 分支）里对应的功能，只作对照：这里的实现都是对照微信的代码重新写的，没有使用它们的代码。

## 聊天界面

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 显示全部聊天工具 | 加号面板里显示所有功能，包括微信在当前聊天里隐藏的，其中有些点了可能没用 | `chat.all_tools` | — | chat/force-enable-all-tools |
| 快捷回到底部 | 往上翻聊天记录后，右下角出现按钮，点一下回到最新消息 | `chat.back_to_bottom` | — | chat/quick-back-to-bottom |
| 整理群成员昵称 | 只影响本机消息上方昵称的显示 | `chat.clean_nicknames` | — | chat/remove-group-member-nickname-control-characters, contacts/limit-group-member-nickname-length |
| 自定义消息气泡 | 用于文字、引用和语音消息，只有你自己能看到 | `chat.custom_bubbles` | beautify/CustomMessageBubbles | beautify/custom-message-bubbles |
| 消息删除动画 | 在聊天里删除消息时，消息化成灰飘走 | `chat.deletion_animation` | — | chat/MessageDeletionAnimation |
| 消息进入动画 | 新消息出现在聊天里时带动画 | `chat.entrance_animation` | — | chat/message-entrance-animation |
| 悬浮输入框 | 输入区域显示为带圆角、边距和阴影的卡片 | `chat.floating_footer` | — | chat/floating-chat-footer |
| 隐藏聊天里的头像 | 消息旁边不再显示头像 | `chat.hide_avatars` | — | chat/hide-outgoing-messages-avatar |
| 自定义输入框提示文字 | 输入框为空时显示你写的文字 | `chat.input_hint` | beautify/CustomInputHint | chat/custom-chat-input-bar-placeholder-text |
| 渲染Markdown | 消息里的粗体、标题、列表、代码和链接按格式显示，只影响本机 | `chat.markdown` | — | chat/markdown-rendering |
| 显示群主和管理员 | 在群聊里给他们的昵称前加上标签，需要群设置里开启“显示群成员昵称” | `chat.member_roles` | — | chat/display-group-member-roles |
| 合并连续消息 | 同一个人连续发的消息靠在一起，只在第一条旁显示头像和昵称 | `chat.merge_rows` | — | chat/merge-messages-into-groups |
| 消息时间与详情 | 在头像上显示每条消息的精确时间，长按菜单里多一项“详情” | `chat.message_details` | chat/DisplayMessageDetails | chat/display-message-details, chat/message-time-enhancements |
| 禁用聊天背景压暗 | 深色模式下聊天背景图保持原来的亮度 | `chat.no_background_dim` | — | beautify/disable-chat-background-dimming |
| 不折叠消息 | 微信把刷屏或重复的长消息折叠成两行时，直接显示全文 | `chat.no_folding` | — | chat/disable-message-collapsing |
| 禁用拍一拍 | 双击头像不会再拍对方，别人仍然可以拍你 | `chat.no_pat` | — | chat/disable-pat |
| 隐藏输入框的语音转文字按钮 | 只隐藏输入框里的按钮，语音消息仍可转文字 | `chat.no_speech_button` | — | chat/disable-speech-to-text-button |
| 不显示正在输入 | 你打字或说话时，对方不会看到“对方正在输入” | `chat.no_typing_status` | chat/DisableTypingStatus | chat/disable-typing-status-uploading |
| 点引用跳到原消息 | 点引用内容时直接定位到原消息，不再单独打开 | `chat.quote_jump` | — | chat/quoted-message-direct-jump |
| 彩虹文字 | 消息文字显示为彩虹渐变色，只有你自己能看到 | `chat.rainbow_text` | — | entertain/rainbow-text |
| 退格键清除引用 | 输入框没有文字时按退格键，取消正要引用的消息 | `chat.remove_quote` | — | chat/quick-remove-quote |
| 旋转头像 | 聊天里的头像会一直转动 | `chat.rotate_avatars` | entertain/ChatAvatarRotator | — |
| 滑动消息快捷操作 | 向左或向右滑动一条消息就能引用或复制 | `chat.swipe_actions` | chat/SwipeToQuoteMessage | chat/swipe-to-quote |

| @所有人 | 在群里写好消息后长按发送按钮，一次选择多个要 @ 的成员：他们的 ID 写进消息来源，消息开头加上同样数量的 @昵称，和微信自己发出的一样；正文里没有 @昵称 时对方收不到提醒。全选也逐个写，最多 200 人：微信只让群主和管理员用 `notify@all`。开了回车键发送时长按加号 | `chat.mention_members` | — | chat_input_bar_menu/MentionMembers |
| 改 @ 显示的名字 | 写好带 @ 的消息后长按发送按钮，填一个名字代替消息里的每个 @昵称 再发出去；也可以在选项里填固定的名字，自己发的每个 @ 都自动换成它，包括“@所有人”发出的。只换文字，消息来源里的成员 ID 不变，所以提醒的人不变。引用消息不支持。开了回车键发送时长按加号 | `chat.mention_name` | — | — |
| 探测群成员的真实姓名 | 借转账的姓名校验把常见中文姓氏逐个当作群成员真实名的首字尝试，不会真的转钱；每次猜测都会向服务器发请求 | `chat.real_name` | chat/RealNameFirstCharBruteForce | chat/BruteForceGroupMemberRealNamesFirstChar, chat/DisplayGroupMemberRealName, chat/DisplayGroupMemberRealNamesLastChar |
| 伪造发给别人的聊天记录 | 用选择的联系人和文字拼出一条转发聊天记录并发到会话，对方看到的是转给他的记录 | `chat.fabricate_history` | — | chat/FabricateChatHistoryMessage |
| 查看对方是否已读 | 写好消息后长按发送按钮（开了回车键发送时长按加号），消息带上一张远程小图，通过自备的服务器统计有多少不同访客加载过它；需要服务器提供 /register、/pixel 和 /count | `chat.read_receipts` | — | chat/ReadReceipts |
| 悬浮标题栏 | 把聊天页的标题栏显示成带边距的圆角卡片，与下方输入框一致 | `chat.floating_header` | — | chat/FloatingChatHeader |
| 重定向文件下载路径 | 把作为附件收到的文件按原文件名放进指定目录，重名时前面加数字 | `chat.redirect_download` | — | chat/RedirectDownloadPath |
## 消息

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 批量撤回 | 长按两分钟内自己发出的消息，可以把它和之后自己发的消息一起撤回 | `message.batch_recall` | — | chat/batch-revoke |
| 屏蔽指定消息 | 含有指定词语的新消息，或在消息菜单里屏蔽的群成员发来的新消息，收到时直接丢弃。这些消息不会保存，之后也无法找回 | `message.block` | — | chat/BlockMessages |
| 修改文字消息的显示 | 长按文字消息可以改成别的文字来显示。只影响这台手机上的显示，消息本身和对方看到的内容不变 | `message.edit_display` | premium/ModifyChatMessageNew | chat/modify-text-message-display |
| 导出聊天记录 | 把一个聊天连同图片、语音、视频和文件导出为下载目录里的压缩包。压缩包没有加密，能读取文件的应用都能打开 | `message.export` | chat/ExportChatRecords | — |
| 转发语音消息 | 长按语音消息时多一项“转发语音”。对方收到的是你发出的新语音，不会注明原来是谁说的 | `message.forward_any` | chat/PttMsgForward | chat/forward-voices, chat/forward-favorite-voices |
| 防撤回 | 别人或群管理员撤回的消息会留在聊天里。撤回前没有加载过的图片和视频可能已经打不开。自己撤回消息不受影响 | `message.keep_recalled` | chat/AntiRevoke, chat/AntiRevokeNew | chat/anti-message-recall |
| 屏蔽@所有人 | 群里@所有人的消息按普通消息处理：免打扰的群不响、列表里也不标记。消息本身不变，单独@你的仍会提醒 | `message.no_at_all_alert` | — | chat/block-at-all-notifications |
| 转发不限聊天数量 | 一次可以转发给超过9个聊天。短时间发给太多人可能被微信限制 | `message.no_forward_limit` | contact/IncreaseForwardingLimit | contacts/remove-message-batch-forward-limit |
| 防图片追踪已读 | 有些卡片的图片放在对方自己的服务器上，一显示就会暴露你何时、从哪里看到。开启后，新消息里的这类图片不再加载，个别应用的卡片会没有图。打开链接或小程序、以及放在微信服务器上的图片不在防护范围内 | `message.no_read_tracking` | — | chat/anti-read-receipts |
| 多选消息不限数量 | 一次可以选中超过100条消息。选得太多时，合并转发可能会失败 | `message.no_select_limit` | — | chat/remove-message-selection-limit |
| 带引用尾注的文字 | 长按文字消息，可以编辑后带上自己设定的一行尾注再发出，样子像引用，对方也能看到 | `message.quote_note` | chat/QuotedMessageFooter | — |
| 一键撤回并编辑 | 长按两分钟内自己发出的文字，点“撤回编辑”就会撤回，并把内容放回输入框 | `message.recall_and_edit` | — | chat/quick-revoke-and-edit |
| 消息复读 | 长按消息时多一项“复读”，点一下就把同样的内容再发到当前聊天。红包和转账不支持 | `message.repeat` | chat/RepeatMessages | chat/repeat-messages |
| 语音、表情、文件保存到本地 | 长按消息时多一项“存到本地”，保存到Download/Nuke。微信还没下载的内容要先打开一次。语音是SILK格式，多数播放器不能直接播放 | `message.save_files` | — | chat/save-voices-to-local-storage、chat/download-images-to-local-storage、chat/save-stickers-to-local-storage、chat/download-files-to-local-storage |
| 加密消息 | 写好消息后长按发送按钮，用此聊天的口令加密发送；不写内容时长按加号可设置口令。开了回车键发送时两种情况都长按加号。长按收到的消息可解密，对方也需要本模块和同一口令。微信看不到内容，但知道谁在何时发给了谁。拿到你手机的人仍可能看到内容 | `message.secure` | — | chat/send-sec-msg, chat/anti-sec-msg |
| 自定义链接卡片 | 在下面填好卡片内容，在聊天里长按加号发送。卡片不带任何应用或公众号来源 | `message.send_card` | — | chat/send-card-message |
| 表情以图片打开 | 长按表情时多一项“看大图”，用微信的图片查看器打开，可以放大和保存 | `message.sticker_as_picture` | chat/OpenEmojiAsImage | chat/view-sticker-as-image |
| 消息转发到朋友圈 | 长按文字、图片、视频或链接，可以带着内容打开发表朋友圈的页面，编辑后再自己发表 | `message.to_moments` | moments/ForwardMessagesToMoments | moments/forward-messages-to-moments |
| 精简消息长按菜单 | 去掉长按消息时用不到的菜单项，微信最多只显示15项 | `message.trim_menu` | — | chat/remove-chat-message-context-menu-items, chat/merge-chat-message-context-menu-items |

## 媒体与表情

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 打开被拦截的文件 | 可以接收和打开被微信判定为有风险的文件。模块不检查文件是否安全，请只打开信得过的文件 | `media.allow_risky_files` | chat/BypassRiskFileBlocking | chat/bypass-risk-file-blocking |
| 自动下载文件 | 收到文件后自动下载，不用再点开。图片和视频请用微信自带的设置。会占用存储空间 | `media.auto_cache` | — | chat/auto-cache-images, chat/auto-cache-files |
| 自动语音转文字 | 打开聊天时自动把别人发来的语音转成文字。由微信的服务器转换，一条一条进行 | `media.auto_speech_to_text` | chat/AutoSpeechToText | chat/auto-speech-to-text |
| 拦截异常尺寸的表情 | 尺寸异常巨大的表情会占满内存，让微信闪退。开启后这类表情显示为损坏 | `media.block_odd_stickers` | — | chat/block-abnormal-size-stickers |
| 猜拳和骰子选结果 | 发送骰子和猜拳表情前先选点数或手势。对方看不出是选的，仅供玩笑 | `media.choose_game_result` | chat/EmojiGameControl | chat/emoji-game-control |
| 半屏相册 | 在聊天里选图片时，相册只占屏幕下方，上面仍能看到聊天。需要 Android 11 | `media.half_screen_album` | — | chat/half-screen-album-picker |
| 聊天发送实况照片 | 在聊天里选图片时可以发送实况照片，微信还没有对你开放时也可用。对方的微信需要支持才能播放 | `media.live_photos` | — | chat/UnlockLivePhotos |
| 图片数量不限 9 张 | 在聊天里一次最多选 99 个图片和视频 | `media.no_count_limit` | limit/UnLockPictureSendLimit | chat/remove-send-media-count-limit |
| 大视频仍按视频发送 | 微信把超过 25 MB 的视频当作文件发送或拒绝发送，开启后最大 1 GB 都按视频发送。微信服务器仍可能拒绝 | `media.no_size_limit` | limit/RemoveVideoSizeLimit | — |
| 解除表情数量上限 | 添加的单个表情可以超过 999 个。云端保存多少由微信服务器决定 | `media.no_sticker_limit` | chat/RemoveCustomStickersLimit | chat/remove-custom-stickers-limit |
| 默认合并发送 | 在聊天里选了三张或更多图片时，自动勾选合并发送，可以手动取消 | `media.send_as_group` | — | chat/auto-enable-send-as-media-group |
| 默认勾选原图 | 在聊天里选图片和视频时自动勾选“原图”，可以手动取消。原图更费流量 | `media.send_originals` | chat/AutoEnableSendOriginalMedia | chat/auto-enable-no-compress-on-send-media |
| 音频作为语音发送 | 在聊天里长按语音按钮选择音频文件，前 60 秒会作为语音发出 | `media.send_voice_file` | — | chat/send-voice-file |
| 表情面板 | 在聊天里长按表情按钮打开自己的表情包，点一下作为表情发送。可以新建多个包，从文件或聊天里添加表情，长按多选后移动或删除；面板里可以打开双击发送、大图显示 | `media.sticker_panel` | beautify/ChatToolbar | chat/sticker-panel, chat/save-to-panel |
| 自动查看原图 | 打开聊天里的图片或视频时自动加载原图，相当于点了“查看原图” | `media.view_originals` | chat/AutoViewOriginalMedia | chat/auto-view-original-media |
| 修改语音时长 | 你发出的语音显示自定的时长，对方看到的也是它而不是真实时长。录音本身不变 | `media.voice_duration` | chat/FakeVoiceDuration | chat/fake-voice-duration |
| 语音面板 | 在聊天里长按语音按钮打开自己的语音包，点一下作为语音发送，可以先试听。可以新建多个包，从文件或聊天里添加语音，长按多选后移动、改名或删除；面板里可以打开双击发送 | `media.voice_panel` | beautify/ChatToolbar | chat/voice-panel, chat/chat-toolbar, chat/chat-input-bar-enhancements |
| 语音始终用扬声器播放 | 播放语音时，靠近耳朵或遮住手机顶部不再切换到听筒 | `media.voice_playback` | — | chat/voice-message-playback-optimization |

| 表情管理器增强 | 在添加的单个表情页面加上全选、全不选、反选和导出按钮 | `media.sticker_manager` | chat/RemoveCustomStickersLimit | chat/StickersManagerEnhancements |
## 主页

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 批量管理会话 | 在加号菜单里添加入口，批量标为已读、免打扰、不显示或删除聊天记录 | `home.batch` | — | batch/batch-delete-chat-history, batch-hide-conversations, batch-mark-as-read, batch-mute-conversations |
| 会话卡片 | 会话列表改为圆角卡片样式 | `home.beautify_list` | beautify/ConversationListBeautify | chat/beautify-conversation-list, beautify/home/BeautifyHome |
| 会话分组标签 | 在会话列表上方按分组筛选，如未读、群聊、好友 | `home.groups` | chat/ChatGroupTab | chat/conversation-grouping、chat/aggregate-chats, chat/add-to-aggregation-folder |
| 隐藏全部会话 | 在加号菜单里添加入口，一键隐藏或恢复整个会话列表 | `home.hide_all` | — | chat/toggle-all-conversations-visibility |
| 全部标为已读 | 在加号菜单里添加入口，一键清除所有会话的未读 | `home.mark_all_read` | chat/MaskAllAsRead | chat/mark-all-as-read |
| 隐藏其他设备横幅 | 电脑或平板登录微信时，会话列表上方不再显示横幅 | `home.no_device_banner` | — | beautify/hide-other-devices-banner |
| 禁用下拉最近页 | 下拉会话列表时自动回弹，不再打开最近使用的小程序页面 | `home.no_recents_page` | — | beautify/hide-home-screen-swipe-down-page |
| 置顶会话 | 自定义置顶会话的顺序，并可禁止折叠 | `home.pinned` | — | chat/super-conversation-pinning, chat/disable-pinned-chats-collapsing |
| 加号菜单入口 | 在主页右上角的加号菜单里添加入口 | `home.plus_menu` | injtector/PlusMenuInject | home_screen_menu/* |
| 快捷按钮 | 在会话列表上显示悬浮按钮，点按弹出常用功能的菜单，可拖动位置。只选一项时点按直接打开。有19个入口可选，也能用“名称=完整类名”加入微信的其它页面 | `home.quick_button` | beautify/AddMainScreenFab | beautify/add-main-screen-fab |
| 侧滑面板 | 在会话列表上向右滑动，打开带有时间、常用功能和未读会话的面板，由设置页的界面绘制。可选在加号菜单里添加入口 | `home.side_panel` | — | beautify/home-side-panel |
| 左滑会话菜单 | 在会话上左滑显示操作按钮，左滑不再切换到通讯录 | `home.swipe_menu` | chat/SwipeToDeleteConversation | chat/swipe-conversation-operations |
| 底部导航栏 | 圆角样式，可隐藏文字和不需要的标签 | `home.tab_bar` | beautify/MaterialTabView | beautify/replace-navigation-bar |
| 精简“我”页面 | 隐藏“我”页面中不需要的入口 | `home.trim_me` | — | beautify/hide-me-tab-page-items, system/use-legacy-wallet-view-in-me-page |

| 启用类QQ标题栏 | 会话页的顶栏改成 QQ 的样子：自己的头像、昵称和状态，右边是加号，下面是圆角的白底和搜索框。点头像打开侧滑面板，点昵称切换状态（只有自己看得到）；可以自定义状态文字、改用微信的颜色。与“主页整页布局改造”同时打开时，顶栏显示在竖栏上方 | `home.qq_title_bar` | — | — |
| 主页整页布局改造 | 在会话列表左侧显示带时间和常用功能的竖栏，隐藏会话页的顶栏；其它三个标签页不变 | `home.rail_layout` | beautify/WeChatHomeLayout | home_screen_panel |
## 联系人与群

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 自动通过好友申请 | 新收到的好友申请里有你设的关键词时，隔几秒自动通过，每天有上限。开启前的申请和微信提示有风险的申请不处理。短时间通过太多人可能让账号受限 | `contacts.accept_requests` | — | contacts/AutoAcceptFriendRequests |
| 添加好友自动备注 | 在申请添加或通过好友的页面自动填好备注，确认前仍可修改 | `contacts.auto_remark` | — | contacts/auto-remark-new-friends |
| 批量操作好友 | 给多个聊天发同一段文字、把多位好友加入新标签，或删除多位好友。每次最多200个，逐个进行并留有间隔，遇到拒绝立即停止。短时间内大量发送或删除可能导致账号功能受限 | `contacts.batch` | — | batch/batch-delete-friends, batch-add-label, mass-send-message |
| “我”页面名片居中 | 在“我”页面，头像居中显示，昵称和微信号排在下方 | `contacts.center_card` | beautify/CenterProfileCard | beautify/center-profile-card |
| 查找已删除你的好友 | 逐个向微信支付服务器查询转账前显示的名字：对方不会察觉，不会转账，也不会对查到的人做任何操作。查不到名字，多半是对方删除或拉黑了你，也可能是对方没有实名，请自行确认。频繁使用可能导致账号功能受限 | `contacts.find_deleted` | contact/DetectDeletedFriends | contacts/detect-deleted-friends |
| 修改好友数量 | 通讯录底部显示你填的好友数量，只影响本机显示 | `contacts.friend_count` | contact/ModifyFriendsCount | contacts/modify-friends-count |
| 显示隐藏的资料设置项 | 在对方资料页的“资料设置”里，显示微信对部分人（如非好友）隐藏的选项。有些选项对他们可能不起作用 | `contacts.hidden_settings` | — | contacts/display-hidden-contact-settings |
| 隐藏联系人 | 选中的好友和群不再出现在聊天列表、通讯录和搜索里，不弹通知，也不计入未读数。要找到他们，点下面的“暂时显示”，或者关闭本功能。来电仍会响铃，朋友圈和通讯录的“群聊”里仍能看到他们，其他设备不受影响 | `contacts.hide` | contact/HideContacts | contacts/hide-contacts, contacts/hidecontacts |
| 自定义好友头像 | 用自选图片代替好友、群或公众号的头像，只在这台手机上显示，别人看不到。点开头像看到的大图仍是原来的 | `contacts.local_avatars` | premium/ReplaceFriendAvatar | contacts/custom-local-friend-avatars |
| 查看群成员发言 | 从群聊打开成员资料页时，多一行“在本群的发言”，列出这台手机上还保存着的消息 | `contacts.member_messages` | — | contacts/display-group-member-messages |
| 新群自动免打扰 | 刚进入一个群时自动设为免打扰（各设备同步），每个群只设一次。已有的群和自己建的群不受影响，之后可随时在群设置里改回 | `contacts.mute_new_groups` | — | contacts/auto-dnd-after-join-group |
| 解除资料长度限制 | 修改昵称、个性签名、状态、群聊名称和群昵称时，可以输入更长的文字。能否保存由微信服务器决定 | `contacts.no_profile_limits` | — | profile/*, entertain/clear-profile-details, chat/remove-group-member-nickname-length-limit |
| 按内部ID打开 | 输入微信内部ID（wxid_开头，或以@chatroom结尾的群ID），直接打开资料页或聊天 | `contacts.open_by_id` | contact/OpenUserCard | contacts/open-conversation |
| 从聊天列表打开朋友圈 | 在聊天列表长按好友，可以直接打开其朋友圈 | `contacts.open_moments` | — | contacts/quick-open-moments |
| 圆形头像 | 把好友和群的头像显示为圆形，只影响这台手机 | `contacts.round_avatars` | entertain/EnableRoundAvatar | contacts/round-avatars |
| 显示微信内部ID | 在好友资料页和群聊信息页显示微信内部使用的ID，点一下可以复制 | `contacts.show_id` | contact/DisplayContactId | contacts/show-wx-id-in-contact-details, contacts/ShowFriendAddTime |
| 查看进群邀请人 | 从群聊打开成员资料页时，可以查看是谁邀请进群的。群主、早期成员和扫码进群的人可能没有记录 | `contacts.show_inviter` | — | contacts/display-group-member-inviter |
| 上传透明头像 | 把带透明部分的图片设为头像时保留透明效果。头像所有人可见；微信服务器仍可能填充透明部分 | `contacts.transparent_avatar` | beautify/UploadTransparentAvatars | profile/upload-transparent-avatars |
| 群成员变动提醒 | 有人离开群或改了群昵称时，在群里显示一行灰字，只有自己看得到。要等微信更新成员列表，会晚几分钟；分不出是自己退群还是被移出 | `contacts.watch_members` | — | chat/monitor-group-member-operations |

| 分裂群组 | 用第二个 ID 在本机打开群聊的副本，消息只留在这台手机上，里面的红包别人领不到 | `contacts.split_group` | contact/SplitGroupChats | contacts/SplitGroupChats, contacts/DeleteFakeGroups |
| 对群成员逐个拨打电话 | 对分裂出的群组反复发起并结束通话流程，会提醒群成员 | `contacts.split_group_call` | contact/SplitGroupCall | contacts/SplitGroupCall |
| 自动添加附近的人 | 保留附近的人页面加载到的人；在该页面右上角的菜单或功能选项里查看 | `contacts.auto_add_nearby` | — | contacts/AutoAddNearbyFriends |
| 清空自己的资料 | 向服务器发送清除地区、性别等资料字段的请求，之后可以重新填写 | `contacts.clear_profile` | — | entertain/ClearProfileDetails |
## 朋友圈

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| AI 评论 | 在朋友圈动态的长按菜单中添加。动态的文字会发送给你的 AI 服务商并生成草稿，由你修改后决定是否发送。需要先设置 AI 服务 | `moments.ai_comment` | moments/AIReplyMoments | — |
| 自动点赞 | 微信加载到所选好友的新动态时自动点赞，逐条间隔进行 | `moments.auto_like` | moments/AutoLikeMoments | moments/auto-like-moments |
| 自动刷新 | 微信运行期间定时加载新的朋友圈内容 | `moments.auto_refresh` | — | moments/auto-refresh |
| 批量删除朋友圈 | 一次选择多条自己的朋友圈并删除 | `moments.batch` | — | batch/BatchManageMoments |
| 底部详细信息 | 在朋友圈每条动态下方显示准确时间等信息 | `moments.details` | — | moments/display-details, moments/custom-details |
| 编辑页返回优化 | 出现「保留当前内容」提示时，再次返回可关闭提示并留在编辑页 | `moments.editor_back` | — | moments/moments-editor-back-optimization |
| 伪集赞 | 长按动态可添加好友点赞，仅在本机显示，他人看不到，好友也没有真的点赞 | `moments.fake_likes` | moments/FakeMomentsLikes | moments/fake-moments-likes |
| 常驻互动消息入口 | 没有新的点赞或评论时，朋友圈顶部仍保留互动消息入口 | `moments.interaction_entry` | — | moments/always-show-interaction-entry |
| 朋友圈和评论防删除 | 好友删除的朋友圈和评论会留在本机并标记“已删除”，前提是微信之前加载过。对方设为你不可见的朋友圈也会有这个标记 | `moments.keep_deleted` | moments/AntiMomentsRevoke | moments/anti-moments-delete, moments/anti-moment-comments-delete |
| 单击不关闭视频播放器 | 单击视频时显示或隐藏控制栏，而不是关闭播放器 | `moments.keep_player` | — | moments/no-close-video-player-on-click |
| 状态防删除 | 好友删除状态后，本机仍保留显示 | `moments.keep_status` | status/AntiStatusRevoke | — |
| 去除广告 | 朋友圈里不再出现广告 | `moments.no_ads` | moments/RemoveMomentsAds | moments/remove-moments-ads |
| 禁止视频自动播放 | 朋友圈中的视频点击后才播放 | `moments.no_autoplay` | — | moments/disable-videos-auto-play |
| 禁用朋友圈折叠 | 向微信请求不折叠营销类动态 | `moments.no_folding` | — | moments/DisableMomentsFolding |
| 转发朋友圈 | 长按朋友圈动态，转发其中的文字、图片、视频或链接 | `moments.repost` | moments/RepostMoments | moments/re-moment, moments/auto-repost-moments |
| 查询增强 | 好友相册显示本机仍有缓存的全部动态，包括已不在对方相册中的内容 | `moments.search` | — | moments/enhance-query |
| 自定义来源尾巴 | 新发布的朋友圈显示你填写的来源应用 | `moments.source_app` | moments/CustomSourceApp | moments/custom-source-app |
| 点击空白处查看详情 | 点击朋友圈动态的空白区域，打开该条动态的详情页 | `moments.tap_details` | — | moments/open-details-on-item-click |
| 上传高清原图 | 发朋友圈时保留图片的原始尺寸，图片过大时上传更慢且可能失败 | `moments.upload_originals` | — | moments/no-compress-uploaded-images |

## 红包与支付

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 自动收款 | 自动收下聊天里别人转给你的钱，和你自己点收款一样。不会付款，也不会退回转账 | `payment.accept_transfers` | chat/AutoReceiveTransferMoney | payment/auto-accept-transfers |
| 修改显示的余额 | 修改服务页、钱包页和转账选择付款方式时显示的余额。只改这部手机上的显示，不影响真实的钱和微信的记录。从钱包点进去的页面仍显示真实金额 | `payment.balance_display` | beautify/ModifyWalletBalanceDisplay, beautify/ModifyTransferWalletBalanceDisplay | payment/modify-wallet-balance-display, payment/modify-transfer-wallet-balance-display |
| 指纹支付 | 微信要求输入支付密码时，验证指纹后自动填入。密码只需保存一次，加密存在这部手机里，只有指纹能解开，手机指纹有变动就会失效。录入过这部手机指纹的人都能付款。如果微信自带的指纹支付可用，建议优先用微信的。需要安卓9以上 | `payment.fingerprint` | premium/FingerprintPay | payment/fingerprint-pay |
| 自动抢礼物 | 自动打开群里收到的礼物，抢在别人前面，可以设置延迟，也可以参与抽奖，群里的其他人能看到。不会替你收下：要自己在聊天里填地址收下，超过 24 小时礼物会退回。私聊的礼物和群里的专属礼物别人抢不走，所以不处理。抢得太快太多可能会被微信风控 | `payment.open_gifts` | — | — |
| 自动抢红包 | 自动打开聊天里收到的红包，也可以点按钮补领最近一天还没打开的。钱会进入你的零钱，聊天里的其他人能看到你领了。抢得太快太多可能会被微信风控 | `payment.open_red_packets` | chat/AutoReceiveRedPacket | payment/auto-open-red-packets, payment/open-history-red-packets |
| 私聊红包自己也能领 | 发给好友的红包变成像群里那样可以分成几个，自己也能领其中一个。个数和金额由你填写，照常付款。只对新发的红包有效。如果提示请求不成功，请关闭此功能再发 | `payment.own_red_packets` | — | payment/allow-private-chat-receive-outgoing-red-packets |
| 红包页面详情 | 红包详情页显示还剩几个、剩多少钱（以微信返回的数据为准），以及每个人领取的准确时间 | `payment.red_packet_details` | — | payment/display-red-packet-details |

## 小程序

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 去除菜单限制 | 小程序禁止转发或复制链接时，菜单里的“发送给朋友”和“复制链接”也能用 | `miniapp.all_menu_items` | miniapps/RemoveMenuLimits | miniapps/remove-menu-limits |
| 调试面板 | 打开小程序时显示微信自带的vConsole按钮，可以看日志、执行命令。重新打开小程序后生效 | `miniapp.console` | — | miniapps/eruda-console |
| 伪装微信版本 | 把另一个微信版本号告诉小程序，用于提示微信版本过低的小程序。你的微信没有的功能仍然不能用 | `miniapp.host_version` | miniapps/SpoofHostVersion | miniapps/spoof-host-version |
| 去除广告 | 小程序和小游戏不再显示广告。看完能得奖励的广告不受影响 | `miniapp.no_ads` | miniapps/RemoveEmbeddedAds、miniapps/RemoveSplashAds、miniapps/RemoveVideoAds | miniapps/remove-embedded-ads、miniapps/remove-splash-ads、miniapps/remove-video-ads |
| 跳过激励广告 | 小程序和小游戏不播放激励广告，直接当作已经看完。有些会向服务器核对，这时拿不到奖励 | `miniapp.skip_reward_ads` | miniapps/SkipRewardedAds | miniapps/skip-rewarded-ads |
| 跳过启动页 | 打开小程序时不显示名称和图标的加载页，准备好之前屏幕是空白的 | `miniapp.skip_splash` | miniapps/SkipSplash | miniapps/skip-splash |

| 小程序绕过防沉迷 | 把阻止未成年人玩小游戏的页面移开；只改变本机显示，游戏服务器仍可能拒绝 | `miniapp.bypass_underage_limit` | experimental/BypassTeenMode | miniapps/BypassUnderageGamingLimit |
## 视频号与公众号

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 文章独立窗口 | 每篇文章都在最近任务中单独成为一个窗口，方便在文章和聊天之间来回切换 | `channels.multi_window` | explore/MultiWebView | official_accounts/use-multi-webview-for-official-accounts |
| 去除公众号文章广告 | 打开公众号文章时不再显示文中和文末的广告。公众号列表里穿插的广告不受影响 | `channels.no_article_ads` | — | official_accounts/remove-official-account-ads, system/remove-article-ads |
| 去除视频号评论区广告 | 视频号评论区中不再出现广告 | `channels.no_comment_ads` | — | shortvideos/remove-comment-ads, shortvideos/disable-comment-size-limit |
| 旧版公众号列表 | 打开公众号时按账号列出，最近更新的在前，不再是文章信息流 | `channels.old_account_list` | — | official_accounts/use-legacy-official-accounts-view, official_accounts/HideOfficialAccountsUnreadDot |
| 保存视频号视频与图片 | 在视频号作品的菜单中加入“保存到相册”，可保存其中的视频或图片 | `channels.save_media` | — | shortvideos/download-media |

## 通话

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 通话时不限制聊天 | 通话时也能录制和播放语音、看视频、拍照、扫码。对方可能会听到声音，视频通话时用相机可能会让通话画面中断 | `calls.no_chat_limits` | voip/RemoveLimitsDuringCalls | chat/remove-limits-during-calls |
| 屏蔽通话铃声 | 语音和视频通话在这部手机上不响铃，来电界面照常显示，注意别漏接。不影响对方手机的铃声 | `calls.no_ringtone` | — | voip/block-voip-ringtone |

| 虚拟视频通话 | 视频通话时用选好的视频代替摄像头画面，对方看到的是这段视频 | `calls.virtual_video` | — | voip/VirtualVoipVideo |
## 界面美化

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 全局背景 | 把图片淡淡地叠在微信各个页面上。看图、视频、拍摄页面和小程序不受影响 | `look.background` | beautify/ApplyGlobalBackground | beautify/apply-global-background |
| 自定义DPI | 单独放大或缩小微信的界面，不影响其他应用 | `look.custom_dpi` | beautify/CustomDpi | beautify/custom-dpi |
| 弹窗背景模糊 | 需要安卓12以上。手机不支持或开着省电模式时系统不会模糊 | `look.dialog_blur` | — | beautify/apply-dialog-background-blur, beautify/BeautifyViewPressEffect |
| 壁纸动态配色 | 把微信的绿色换成手机壁纸的颜色，需要安卓12以上。聊天气泡等图片的颜色不变。重启微信后生效 | `look.monet` | beautify/MonetEngineModuleGenerator | beautify/monet-engine, beautify/themes |
| 旋转图片 | 微信里的图片和图标会一直转动。仅供娱乐，会更耗电 | `look.rotate_images` | — | entertain/image-rotation |
| 自定义启动页 | 微信启动时显示你选的图片。在它之前系统可能会闪过微信原来的画面。重启微信后生效 | `look.splash` | beautify/WeChatLaunchSplash | — |

## 自动化

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| AI 助手 | 在首页加号菜单中添加入口。你的 AI 服务可以使用下面勾选的能力；任何改动都会先经你确认。你输入的内容以及工具读取到的名称、聊天内容等会发送给该服务商。需要先设置 AI 服务 | `automation.agent` | — | system/we-agent |
| AI 回复 | 在所选会话里由你的 AI 服务自动回复。这些会话最近的消息以及群成员名称会发送给该服务商。需要先设置 AI 服务 | `automation.ai_chat` | chat/AIChat | — |
| AI 服务 | AI 功能使用的服务器，支持 OpenAI 聊天格式的服务商。没有预设任何服务，单独开启本项不会发送任何内容 | `automation.ai_service` | — | — |
| 自动回复 | 在所选会话里按消息中的关键词，用你写好的内容自动回复。每条消息最多回复一次，次数上限可避免两个机器人互相回复没完没了。仅在微信运行时有效 | `automation.auto_reply` | chat/ChatAutoReply | chat/autoreply |
| 定时发送 | 在设定的时间向会话或朋友圈发送文字，可单次或重复。仅在微信运行时有效；错过的会补发或放弃，不会重复发送 | `automation.scheduled` | chat/ScheduledTasks | — |
| 脚本 | 运行你自己的 JavaScript：接收新消息并使用你允许的能力，且仅限为它选择的会话。脚本无法访问网络和文件。请只使用你看得懂的脚本 | `automation.scripts` | — | scripting_java, scripting_python |
| AI 总结会话 | 在会话列表的长按菜单中添加总结。确认后，该会话最近的消息及发送者名称会发送给你的 AI 服务商。需要先设置 AI 服务 | `automation.summarize_chat` | chat/ChatRecordAnalysis | — |

## 其他

| 功能 | 说明 | ID | 旧版 Nuke | WeKit |
|---|---|---|---|---|
| 始终显示网页菜单 | 网页无法再隐藏右上角菜单，也无法隐藏其中的分享、复制链接等选项 | `other.all_web_menu` | — | system/enable-webview-features |
| 自动确认登录 | 电脑或平板请求登录你的账号时，微信直接同意，不等你点按。注意：开启期间，任何人只要让你的手机扫了登录码，或使用你登录过的电脑，就能进入你的账号。微信提示有风险的请求仍会问你 | `other.approve_login` | experimental/AutoWinLogin | system/auto-approve-device-login |
| 禁用热更新 | 微信不再从服务器下载补丁替换自己的代码，避免模块的功能因此失效。已经装上的补丁会保留到更新微信为止 | `other.block_patches` | experimental/DisableHostHotUpdates | system/disable-host-hot-updates |
| 清理缓存 | 删除一天内没有改动过的缓存、日志和崩溃记录。聊天、图片和小程序不受影响 | `other.clean_cache` | — | system/auto-clean-cache |
| 虚拟定位 | 微信和小程序得到的是你选的位置，不影响其他应用。周围的网络信息仍可能暴露真实位置 | `other.fake_location` | experimental/FakeLocation | system/fake-location |
| 灰度测试开关 | 微信用这些开关给部分用户试用新功能。改错可能会让页面出问题，由服务器决定的功能改了也没用。有些要重启微信才生效 | `other.flags` | — | system/feature-flag-manager |
| 隐藏模块 | 微信在应用列表里找不到本模块、Xposed和Root管理器，错误报告里也没有它们的代码。这不能隐藏全部痕迹，也不保证不封号 | `other.hide_framework` | experimental/BlockXposedDetection | system/prevent-xposed-detection, system/hide-module-from-app-list, system/spoof-environment |
| 隐藏VPN | 微信发现不了手机开着VPN，登录时也不会上报。服务器仍能看到VPN的IP地址 | `other.hide_vpn` | experimental/HideVpn | — |
| 微信日志输出到logcat | 供开发调试，在电脑上用adb logcat查看。日志里可能有名字和账号信息，不要发给别人 | `other.host_logs` | — | debug/redirect-host-logs |
| 打开微信内部链接 | 输入weixin://链接，直接打开微信里的对应页面。不清楚用途的链接不要打开 | `other.internal_links` | — | debug/launch-internal-urls |
| 步数排行榜自动点赞 | 微信运行时每天给微信运动排行榜里的好友点赞一次。对方能看到是你点的。自动操作太多可能会被微信限制 | `other.like_steps` | — | system/auto-like-sports-rank |
| 禁止自动调亮屏幕 | 打开付款码、收款码和卡券时不再调亮屏幕。扫不出来时请自己调高亮度 | `other.no_high_brightness` | experimental/DisableHighBrightness | system/disable-high-brightness |
| 解除二维码限制 | 只能用相机扫的二维码，从相册选择或长按图片也能识别 | `other.no_qr_limit` | experimental/RemoveQrCodeScanLimit | system/remove-qr-code-scan-limit |
| 移除分享签名校验 | 修改过或重新签名的应用也能分享到微信、用微信登录。开启后微信认不出冒充别人的应用 | `other.no_share_check` | experimental/RemoveExternalAppSharingSignatureVerify | system/remove-external-app-sharing-signature-verify, chat/ExternalSharingEvolved |
| 忽略存储空间不足 | 手机空间快满时，微信照常使用，不再只显示清理提示。空间真的用完时，消息和图片可能存不下来 | `other.no_storage_warning` | — | system/disable-low-available-storage-detection |
| 关闭提示 | 关闭微信自己弹出的提示 | `other.no_toasts` | — | system/disable-resume-watching-toast, system/disable-share-screenshot-toast |
| 去除网页安全提示 | 直接打开被微信拦截或需要先确认的网页。开启后，即使是微信已知的诈骗网页也不再提醒，请自行核对网址。证书错误仍会提示 | `other.no_web_warnings` | experimental/DisableWebViewSafetyWarnings | system/disable-webview-safety-warnings |
| 通知增强 | 在微信通知上直接回复或标为已读，并可为会话单独设置 Android 通知渠道。微信主进程未运行时到达的通知不受影响 | `other.notifications` | — | notifications/notifications-evolved, notifications/CustomNotifications |
| 用系统浏览器打开链接 | 点击链接时用手机的浏览器打开，而不是在微信内打开 | `other.open_links_outside` | simplify/OpenLinksInSystemBrowser | system/link-external-app-jump |
| 省电模式 | 限制微信每次阻止手机休眠的时间。锁屏后收消息和下载可能会变慢 | `other.power_saver` | — | system/power-saver, system/nerf-background-process-checker |
| 二维码扫描记录 | 保存最近200次扫码得到的内容，可以查看和复制。记录只在本机，里面可能有登录或收款链接 | `other.qr_history` | — | system/qr-code-record |
| 修改运动步数 | 修改微信从这部手机读到的步数。手表和手环的步数不变，突然增加太多时服务器可能不接受 | `other.steps` | experimental/ModifySportsStepCount | system/modify-sports-step-count |
| 平板模式 | 登录页会提供“作为平板登录”，账号可以同时留在另一部手机上。部分页面的布局会和折叠屏上一样 | `other.tablet_mode` | platforms/FocusPadMode | system/force-tablet-mode |
| 记录数据库密码 | 把微信打开数据库时用的密码和加密设置写进模块日志，方便在电脑上打开数据库文件 | `other.database_credentials` | — | debug/LogDatabaseCredentials |
| 内存分析 | 查看进程内存里 Java 堆、原生内存和其它部分的占用 | `other.profile_memory` | — | debug/ProfileMemory |
| 复制调试信息 | 调用「关于微信」生成反馈用的调试信息并复制到剪贴板 | `other.debug_info` | — | debug/CopyWeChatDebugInfo |
| 开发者调试工具 | 向微信服务器发送手写的请求并查看回答，显示进程的基本信息 | `other.developer_tools` | — | debug/Experiments, debug/CrashInterceptor, debug/NativeCrashInterceptor, debug/TriggerCrash, debug/SendPacket |
| 清除 Frida 标志 | 清除环境上报第 128 个字段里由已加载 Frida 代理留下的位；只改变收集到的字节，服务器是否接受未知 | `other.clear_frida_flag` | experimental/NormalizeEnvironmentReport | — |
| 局域网 Web 页面 | 用 HTTP 提供一个简单的进程状态页面；默认只监听回环地址，可用 adb forward 访问，监听局域网需打开开关并设置令牌 | `other.lan_web` | item/webui/WebUiServer | system/servers/ApiServer |
| 预见性返回动画 | 打开 ActivityInfo 的隐藏标志，让 Android 对微信页面播放预见性返回动画；部分自定义返回处理的页面可能异常 | `other.predictive_back` | — | system/predictive_back |
