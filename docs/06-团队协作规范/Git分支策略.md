# Git 分支策略

## 1. 分支模型

采用 **主干开发（Trunk-Based）+ 短生命周期功能分支**：

```
main ─────●─────────●─────────●─────────●──→  可随时部署
           \       /           \       /
            feature/…          fix/…
```

**核心原则**
- `main` 始终可构建、可部署、测试全绿。
- 分支生命周期尽量短（建议 ≤ 3 天），避免长分支合并地狱。
- 所有合并必须经 PR + Code Review，禁止直接 push 到 `main`。

## 2. 分支命名

| 类型 | 格式 | 示例 | 说明 |
|---|---|---|---|
| 功能 | `feature/<简短描述>` | `feature/v11-design-tokens` | 新功能或改造 |
| 修复 | `fix/<问题简述>` | `fix/login-lock-count` | 修 Bug |
| 重构 | `refactor/<范围>` | `refactor/widget-loading` | 不改行为的结构调整 |
| 文档 | `docs/<主题>` | `docs/team-conventions` | 仅文档 |
| 测试 | `test/<模块>` | `test/org-service-cases` | 仅补测试 |
| 紧急 | `hotfix/<问题简述>` | `hotfix/token-expire` | 生产紧急修复，从 `main` 切 |

**命名约定**
- 全小写、连字符分隔，不用下划线、不用中文。
- 描述控制在 3~5 个单词，能看懂改什么。
- 分支名与 PR 标题保持一致或强相关。

## 3. 标准操作流程

### 3.1 开始任务

```bash
# 确保 main 最新
git checkout main
git pull --ff-only

# 切分支
git checkout -b feature/v11-design-tokens
```

### 3.2 开发中同步 main

优先 **rebase**（保持线性历史）：

```bash
git fetch origin
git rebase origin/main
```

> ⚠️ rebase 会改写提交历史：**仅适用于尚未 push 的本地提交**。
> 已 push 的分支改用 `git merge origin/main`，避免他人基于旧提交工作。

### 3.3 提交与推送

```bash
git add <具体文件>          # 不要用 git add .
git commit -m "feat(web): 建立设计 token 体系"
git push -u origin feature/v11-design-tokens
```

### 3.4 提 PR

PR 描述模板：

```markdown
## 改了什么
- 新建 src/styles/tokens.css（95+ 变量）
- 20 个页面内联样式 token 化，182 → 8

## 为什么
- V1.0 样式硬编码散落，改一处主题需修改 20+ 文件

## 怎么验证
- [x] npm run build 通过
- [x] grep 硬指标：内联 ≤30、色值 0、emoji 0
- [x] 登录/工作台/流程列表手工回归

## 影响范围
- 前端全局样式（需 QA 全页面视觉核对）
- 接口契约零改动
```

### 3.5 合并

- 使用 **Squash merge**，一个 PR 对应 `main` 上一个提交。
- 合并后删除源分支。
- 合并前必须：CI/自测通过 + 至少 1 人评审通过 + 无未解决评论。

## 4. 冲突处理

1. 冲突只由**分支作者**解决，评审人不介入改代码。
2. 语义冲突（双方都改了同一逻辑）必须先沟通，再决定保留哪一方。
3. 解决后重新跑全量自测，不能只跑冲突文件。

## 5. 提交粒度

- 一个 PR 聚焦**一个主题**。
- 本项目的合理粒度示例：
  - `feature/v11-design-tokens` — 只做样式基建（5 个 CSS 文件 + main.ts）
  - `feature/v11-page-states` — 只做三态组件与页面接入
  - `test/auth-service-cases` — 只补 auth 模块测试
  - `refactor/dashboard-parallel-load` — 只改 Dashboard 加载并发
- 反例：一个 PR 同时改样式 + 加业务功能 + 改数据库结构 → **必须拆分**。

## 6. 更新记录

| 日期 | 更新人 | 内容 |
|---|---|---|
| 2026-11-30 | 交付团队 | 首次建立 |
