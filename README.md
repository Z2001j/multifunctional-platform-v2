# 功能平台（Multifunctional Platform）

公司内部多功能服务平台：统一账号 / 组织人员 / 自研流程引擎 / 问卷 / 自定义工作台。

## 技术栈

- 后端：Spring Boot 3.3.4 · Spring Cloud 2023.0.3 · JDK 21 · PostgreSQL 16 · Redis 7 · Kafka 3.7 · Sa-Token · MyBatis-Plus · Flyway
- 前端：Vue 3.5 · Vite 5 · TypeScript · Element Plus · Pinia · Vue Router
- 文档：[docs/README.md](docs/README.md)（PRD / 系统设计 / 数据库 / 接口 / 时序图 / 原型 / UX / 开发计划）

## 服务清单

| 服务 | 端口 | 职责 |
|---|---|---|
| mfp-gateway | 8080 | 统一入口、令牌前置校验、路由 |
| mfp-auth | 8101 | 登录/会话/权限模型/系统管理 |
| mfp-org | 8102 | 员工档案与工号体系/换工号/转岗离职/部门/群组/导入导出 |
| mfp-workflow | 8103 | 自研流程引擎/表单/字段级权限/问卷/元数据绑定 |
| mfp-portal | 8104 | 首页组件/个人布局/默认模板 |
| mfp-message | 8105 | 消息模板/站内信/审计日志落库 |
| mfp-web | 5173 | 前端 SPA |

## 快速启动

```bash
# 1. 基础设施（PostgreSQL/Redis/Kafka）
docker compose up -d

# 2. 后端
mvn -DskipTests package
java -jar mfp-auth/target/mfp-auth-1.0.0-SNAPSHOT.jar &
java -jar mfp-org/target/mfp-org-1.0.0-SNAPSHOT.jar &
java -jar mfp-workflow/target/mfp-workflow-1.0.0-SNAPSHOT.jar &
java -jar mfp-portal/target/mfp-portal-1.0.0-SNAPSHOT.jar &
java -jar mfp-message/target/mfp-message-1.0.0-SNAPSHOT.jar &
java -jar mfp-gateway/target/mfp-gateway-1.0.0-SNAPSHOT.jar &

# 3. 前端
cd mfp-web && npm install && npm run dev   # http://localhost:5173
```

**内置管理员**：账号 `a00000001`（张三 · `zhang san 00000001`），初始密码 `a00000001!`，首次登录须修改。

## 已验证的核心链路（端到端）

- 登录认证（短工号 + 初始密码 + 首登强制改密 + 会话权限快照）
- 员工录入 → 自动生成：工号（全局递增 8 位）/ 长工号 / 短工号 / 11 位平台人员 ID / 初始账号
- 换工号：旧短工号立即失效、未改密用户密码随新短工号重置、权限与历史不变、换号留痕
- 流程：定义发布 → 发起 → 条件路由（金额>5000 → 财务审批）→ 审批 → 办结
- 字段级权限（服务端裁剪）：无权字段不出现在接口响应；流程级权限：非相关人 403
- 消息链路：节点待办 → Kafka → 模板渲染 → 站内信 → 未读角标
- 单元测试 18 个全绿（工号体系 / 条件与按钮规则 / 字段级权限评估器）

## 开发

- 里程碑与任务：[docs/05-开发计划/开发计划.md](docs/05-开发计划/开发计划.md)
- 进度看板：[docs/05-开发计划/开发进度.md](docs/05-开发计划/开发进度.md)
- 生产部署：各服务 `--spring.profiles.active=prod`（Nacos 注册 `--docker compose --profile nacos up -d nacos`）
