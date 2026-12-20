# Commit 规范（Conventional Commits）

## 1. 格式

```
<type>(<scope>): <subject>

<body>

<footer>
```

- **type**：必填，见下表
- **scope**：可选，模块名或域名，如 `web` `auth` `org` `wf` `msg` `portal`
- **subject**：必填，一句话祈使句，不超过 50 字，不以句号结尾
- **body**：可选，说明「为什么」，不重复「是什么」
- **footer**：可选，关联 issue / breaking change

## 2. type 取值

| type | 含义 | 示例场景 |
|---|---|---|
| `feat` | 新功能 | 新增消息模板管理页 |
| `fix` | 修 Bug | 修复换工号后旧会话未失效 |
| `refactor` | 重构（不改行为） | Dashboard 串行加载改并行 |
| `docs` | 仅文档 | 补协作规范 |
| `test` | 仅测试 | 补 auth 模块单测 |
| `style` | 格式/样式（不改逻辑） | token 化内联样式、emoji 换图标 |
| `chore` | 构建/配置/依赖 | 调整 vite 分包 |
| `perf` | 性能优化 | 列表分页查询加索引 |

## 3. 本项目真实示例

```text
feat(web): 建立四层样式体系与统一交互三态

新增 tokens/reset/utilities/element-overrides 四层 CSS，
引入 AppIcon/PageState/AppTable 基础组件，20 个页面接入加载/空/错误态。
改造前 182 处内联样式降至 8 处，硬编码色值清零。

Refs: V1.1-P0-1, V1.1-P0-2
```

```text
test(auth): 补齐登录锁定与密码策略单测

新增 3 个测试类共 16 个用例，覆盖账号不存在/停用/锁定、
连续失败 5 次锁定 30 分钟、密码强度校验、权限快照过滤。
未使用 Testcontainers，纯 Mockito 不起 Spring 容器。
```

```text
fix(org): 修正换工号后未改密用户密码未重置

事件 payload 补带 newShortNo，auth 消费者据此重置密码。
回归：旧短工号登录失败、新短工号+! 可登录。
```

```text
docs: 建立团队协作规范与交付流程

新增 docs/06-团队协作规范/ 下 6 份文档，
覆盖分支策略、提交规范、代码风格、CR 清单、验收模板。
```

## 4. 反例（禁止）

| 反例 | 问题 |
|---|---|
| `update` | 看不出改了什么 |
| `fix bug` | 无 scope、无具体信息 |
| `feat: 加了很多东西` | 粒度过大，应拆分 |
| `feat(web): 修改样式。` | 句号结尾；纯样式应为 `style` |
| `WIP` | 中间态提交不允许进 `main`（本地可，合并前必须 squash） |

## 5. 提交粒度

- **一次提交只做一件事**：一个功能点、一个 bug、一类测试。
- 提交前用 `git diff --staged` 自查，不夹带调试代码、注释掉的旧代码、临时文件。
- 允许本地多次 `WIP` 提交，合并到 `main` 前用 squash 整理成规范消息。

## 6. 与 PR 的关系

- PR 标题 = 首个 commit 的 subject（保持一致）。
- PR 描述 = commit body 的扩写（含验证清单）。
- 多 commit 的 PR 在 squash 时重新整理 message，不简单拼接。

## 7. 更新记录

| 日期 | 更新人 | 内容 |
|---|---|---|
| 2026-11-30 | 交付团队 | 首次建立 |
