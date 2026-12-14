# hermes/ — 分发给 Hermes Agent 的东西

这个目录装的是**给 Hermes agent 用**的东西（skill / plugin / tool），
不是给眼镜或手机 App 用的代码。

| 路径 | 是什么 |
|---|---|
| `skills/lingjindu/` | 生成灵津渡手机 App 配对二维码的 skill（profile 名 + server 地址 + API key） |

## 怎么装到 Hermes agent

**skill**：把 `skills/<name>/` 整个目录拷进该 profile 的 skills 目录：

```
%LOCALAPPDATA%\hermes\profiles\<profile>\skills\<category>\<name>\
```

然后让 agent「装这个 skill，然后出配对码」。

**plugin / tool**（以后加）：Hermes 的 plugin 是 `~/.hermes/plugins/<name>/` 下的
带 `plugin.json` 的目录，tool 是 Python 函数直接暴露给 agent 调用。
放这里只是为了**跟项目源码同仓、便于分发**，实际安装仍是拷到 Hermes 自己的目录。

## 为什么放仓库而不是只放 profile

- 这套东西要给**别人 / 别的机器上的 agent** 用 → 必须能跟着仓库走。
- 仓库里**不放任何明文密钥**：配对码脚本运行时从本机 dotenv 读 key，用完即删 PNG。
