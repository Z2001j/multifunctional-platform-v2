# 功能平台 V1.2 表单设计器增强 系统设计

| 项 | 内容 |
|---|---|
| 文档版本 | v1.2 |
| 编写日期 | 2026-12-01 |
| 编写人 | 高见远（架构师） |
| 关联文档 | [V1.2 PRD](../01-需求文档/V1.2表单设计器增强PRD.md) / [V1.1 设计](./V1.1迭代优化设计.md) |
| 文档状态 | 开发依据 |
| 铁律 | 最大列数 4；动作仅 5 种；后端必填复核；tip 用问号 tooltip；`mfp-api` / `FieldPermissionEvaluator` / 数据库结构零改动 |

---

## 0. 代码诊断（实测，不是估算）

> 口径：完整读取 PRD + `FormDesigner.vue`、`TaskDetail.vue`、`InstanceDetail.vue`、`SurveyList.vue`、`api/index.ts`、`FormService.java`、`FieldPermissionEvaluator.java`、`InstanceQueryService.java`、`FormDefinition.java`，并延伸追查 `WorkflowEngine.java`、`TaskController.java`、`SurveyService.java`、`ConditionEvaluator.java`、`ProcessModel.java`、`ErrorCode.java`、现有单测。

### 0.1 前端现状

| 文件 | 实测结论 |
|---|---|
| `FormDesigner.vue` | 单列 `.fd-canvas`，`v-for` 纵向列表；字段存原始 `any[]`；选项用 `optionsStr` 文本域（每行一个），`buildSchema()` 只输出 `{fields:[...]}`，**没有 layout / rules / defaultValue / placeholder / span**；`tip` 有保存但设计器无预览。控件类型常量 8 种，无 RADIO/CHECKBOX。 |
| `FormDesigner.vue` | **现存缺陷**：`doSave()` 第 124 行调用 `formCreate`，但 `import` 只有 `formDetail, formSave, formPublish` —— 新建表单路径会 `ReferenceError`。本轮顺带修复。 |
| `TaskDetail.vue` | `form = reactive<any>({})`，加载时 `Object.assign(form, data.formData)`；`schemaFields = computed(() => safeJsonParse(data.formSchema \|\| '{}', {})?.fields \|\| [])`。 |
| `TaskDetail.vue` | **现存严重缺陷（P0 阻塞）**：后端 `InstanceQueryService.taskDetail()` 放入响应的是 **已反序列化的 Map**（`JsonUtil.fromJson(..., Map.class)`），而 `safeJsonParse()` 对非字符串直接返回 fallback `{}`。因此 `schemaFields` 恒为 `[]`，页面永远显示"本节点无需填写表单"。本轮由 `FormRenderer` 同时接受 `string \| object` 修复。 |
| `TaskDetail.vue` | 提交口有三条：`taskComplete(taskId, {action, opinion, formData: editable?form:undefined, ...})`、`taskSaveDraft(taskId, form)`、`surveySubmit(taskId, form)`；`form` 是 reactive 对象引用，直接作为请求体。 |
| `InstanceDetail.vue` | **完全不解析 schema**：用 `el-descriptions :column="2"` 遍历 `data.formData` 的 **原始 key** 作 label，没有字段标签、类型、tip、布局。需要改为 `FormRenderer` 只读模式。 |
| `SurveyList.vue` | **与 PRD 描述不符**：该文件是问卷*管理*页（列表 / 发送向导 / 统计弹窗），**没有任何表单填写渲染**。真正的问卷填写在 `TaskDetail.vue`（`isSurvey` + `doSurveySubmit`）。本轮处理方式见 §4.5。 |
| `api/index.ts` | 接口签名已确认，全部沿用；无新增接口需求。 |

### 0.2 后端现状

| 位置 | 实测结论 |
|---|---|
| `FormService.validateSchema` | 仅两步校验：① `fields` 必须是 `List`；② 每个 field 的 `key` 非 null 且非空白。**没有** type / options / layout / rules / 重复 key 校验。调用点：`create()`、`save()`（草稿另存版本与原地更新）、`publish()`，共 4 处，扩展单点即可全覆盖。 |
| `FieldPermissionEvaluator` | 纯静态工具，零 Spring 依赖。`filterForView(perms, data, rel)`（读取裁剪）、`filterForEdit(perms, data, rel, droppedKeysOut)`（写入过滤）。未知规则 fail-closed。本轮**零改动**。 |
| 读取裁剪发生点 | `InstanceQueryService.instanceDetail()` / `taskDetail()` → `engine.viewData()` → `FieldPermissionEvaluator.filterForView()`；结果放入 `formData`。`formSchema` 原样返回（未裁剪）。 |
| 写入过滤发生点 | `WorkflowEngine.mergeFormData()` → `FieldPermissionEvaluator.filterForEdit()` → `current.putAll(allowed)` → 落库。任务 complete(SAVE/AGREE) 与 saveDraft 都走这里。 |
| **服务端必填校验** | **不存在**。全仓搜索 `required` 在后端仅出现于实体注释/JSON 字段，`WorkflowEngine`、`TaskController`、`SurveyService` 均无任何必填检查。PRD 问"挂在哪里"——答案是**需要新建挂载点**，不是扩展既有校验。 |
| 提交请求体 | `CompleteReq.formData: Map<String,Object>`；`/tasks/{id}/save` 与 `/tasks/{id}/survey-submit` 直接收 `Map<String,Object>`。表单值**能拿到**，无需改契约。 |
| 问卷提交缺口 | `SurveyService.submitSurvey()` 直接调 `engine.createFormData(...)` 落库，**绕过 `filterForEdit`**。当前问卷流程定义由 `send()` 自动生成、`content` 中没有 `fieldPerm`，所以现网无实际越权；但这是一条潜在越权通道，本轮顺带补上（调用既有 evaluator，evaluator 本身不改）。 |
| 发起流程缺口 | `WorkflowEngine.startInstance()` 直接 `saveFormData(...)`，同样无必填校验。本轮一并纳入（Dashboard 的发起表单是硬编码字段，见技术债）。 |
| `ErrorCode` | 复用 `W_FORM_INVALID(30007, "表单校验未通过")`，不新增错误码。 |
| 测试基线 | 后端仅 2 个 workflow 单测（纯 JUnit5，无 Spring 上下文）；前端无测试框架。 |

### 0.3 诊断出的 10 条硬事实

1. **必填复核没有挂载点**，必须新建 `FormRuleEvaluator` 并在 3 条提交链路（complete/start/survey-submit）挂接。
2. `mergeFormData()` 是任务提交的**唯一写入漏斗**，但问卷提交和发起流程绕过了它。
3. `formSchema` 是 **Map 而非字符串**，`TaskDetail` 的 `safeJsonParse` 把它吞成了空表单。
4. 前端拿不到 `fieldPerm`（响应里没有），因此**无法独立判定字段是否被权限裁剪**。
5. `formData` 只含"有值的字段"：空字段也缺 key，直接用 `Object.keys(formData)` 判断裁剪会把"空但可见"误判为"不可见"。→ 见 §5.5 解法。
6. `SurveyList` 不是填写页；问卷填写在 `TaskDetail`。
7. `InstanceDetail` 目前按 key 展示，未用 schema。
8. `Dashboard.vue` 发起表单（title/amount/reason）是**第 4 个渲染点**，硬编码，V1.2 不纳入（技术债）。
9. `FormDesigner` 新建表单路径缺 `formCreate` import。
10. `contains` 对 SELECT 的语义、隐藏字段的 required 豁免、循环依赖防护，PRD 有约定但缺可执行细节 → 本设计给出同构算法 + 测试向量。

---

## 1. 实现方案（Implementation Approach）

### 1.1 三个难点与解法

| 难点 | 解法 |
|---|---|
| **前后端规则语义一致**（不能共享代码：TS vs Java） | 把语义收敛为一份**纯函数契约**（§2.3）+ **同一组测试向量**（附录 A）。JS 与 Java 各自实现 `canon / isEmpty / evalOp / coerce / evaluate`，禁止引入表达式引擎、禁止依赖宿主语言特性（如 JS 弱比较、Java 反射）。 |
| **权限裁剪不可被联动复活**，且前端拿不到权限规则 | 后端在**响应内容不变形**的前提下，给 `formData` 补齐"可见但无值"字段的 `null`（§5.5）。前端 `visibleKeys = Object.keys(modelValue)` 即精确等于服务端裁剪结果；规则求值只在 `visibleKeys` 内生效。evaluator 零改动。 |
| **隐藏字段 required 不能误判，但又不做后端行为镜像** | 后端只计算一份**临时可见性状态**用于"是否参与必填复核"，不落库、不返回、不影响数据过滤（§5.3）。 |

### 1.2 架构分层（依赖单向）

```
设计层  FormDesigner.vue ──> FieldPropertyPanel.vue / RuleEditor.vue ──> formSchema.ts
                                          │
运行层  TaskDetail / InstanceDetail / SurveyList ──> FormRenderer.vue
                                                       ├──> formSchema.ts（归一化/布局/默认值）
                                                       └──> useFormRules.ts（规则求值 + watch）
后端层  FormService ──> FormRuleEvaluator（校验期：常量/结构校验）
        WorkflowEngine / SurveyService ──> FormRuleEvaluator（提交期：必填复核）
                                       ──> FieldPermissionEvaluator（零改动，提供可见/可编辑键集）
        InstanceQueryService ──> FieldPermissionEvaluator（可见空值补齐）
```

### 1.3 技术选型（**不引入任何新依赖**）

| 能力 | 选型 | 理由 |
|---|---|---|
| 分栏布局 | 原生 **CSS Grid**（`repeat(cols, minmax(0,1fr))` + `grid-auto-flow: row dense`） | PRD 允许"等价 grid"；比 `el-row/el-col` 24 栅格换算更少，权限裁剪后自动补位天然支持 |
| 控件 | 现有 Element Plus：`el-input/el-input-number/el-date-picker/el-select/el-radio-group/el-checkbox-group/el-tooltip` | 已有依赖 |
| tip 图标 | `@element-plus/icons-vue` 的 `QuestionFilled` | 已有依赖，符合"问号 tooltip"拍板 |
| 状态 | Vue 3.5 `ref/computed/watch` + 现有 `reactive` form | 已有依赖 |
| 后端求值 | 纯 Java 静态工具类（无 Spring、无 Aviator） | 规则是 5 op + 5 action，表达式引擎属于 P1/P2 边界 |
| 校验错误 | 复用 `ErrorCode.W_FORM_INVALID` | 不改 `mfp-common` |

### 1.4 Required Packages

```
vue@^3.5.13                    （已有）组合式 API
element-plus@^2.8.8            （已有）表单控件 / tooltip / grid 容器
@element-plus/icons-vue@^2.3.1 （已有）QuestionFilled
typescript@^5.6.3              （已有）类型约束
vite@^5.4.11                   （已有）构建
spring-boot-starter-test       （已有，test scope）JUnit5 + Mockito，无需改 pom
```

> **新增依赖：0。** `mfp-api`、`mfp-common`、Flyway 脚本、数据库表结构均不动。

---

## 2. Schema 数据结构

### 2.1 完整 JSON 示例（存于 `FormDefinition.schemaJson` 字符串）

```json
{
  "layout": { "columns": 3 },
  "fields": [
    {
      "key": "applyType",
      "label": "申请类型",
      "type": "SELECT",
      "required": true,
      "span": "auto",
      "options": ["差旅", "办公"],
      "defaultValue": "办公",
      "placeholder": "请选择申请类型",
      "tip": "差旅需补充出差城市与费用明细"
    },
    {
      "key": "applicant",
      "label": "申请人",
      "type": "TEXT",
      "required": true,
      "span": "auto",
      "placeholder": "请输入姓名",
      "tip": ""
    },
    {
      "key": "amount",
      "label": "金额",
      "type": "AMOUNT",
      "required": false,
      "span": "auto",
      "min": 0,
      "max": 50000,
      "placeholder": "0.00",
      "defaultValue": 0
    },
    {
      "key": "travelDate",
      "label": "出差日期",
      "type": "DATE",
      "required": false,
      "span": "auto",
      "defaultValue": "2026-01-01",
      "placeholder": "选择日期"
    },
    {
      "key": "city",
      "label": "出差城市",
      "type": "TEXT",
      "required": false,
      "span": "auto",
      "placeholder": "如：深圳"
    },
    {
      "key": "costItems",
      "label": "费用明细",
      "type": "CHECKBOX",
      "required": false,
      "span": "auto",
      "options": ["交通", "住宿", "餐饮"],
      "defaultValue": []
    },
    {
      "key": "reason",
      "label": "申请事由",
      "type": "TEXTAREA",
      "required": false,
      "span": "full",
      "placeholder": "请说明用途"
    }
  ],
  "rules": [
    {
      "id": "r_1733000000000_a1b2",
      "when": { "field": "applyType", "op": "eq", "value": "差旅" },
      "then": [
        { "target": "city", "action": "show" },
        { "target": "city", "action": "required" },
        { "target": "costItems", "action": "show" },
        { "target": "costItems", "action": "setValue", "value": ["交通"] }
      ]
    },
    {
      "id": "r_1733000000001_c3d4",
      "when": { "field": "applyType", "op": "eq", "value": "办公" },
      "then": [
        { "target": "city", "action": "hide" },
        { "target": "city", "action": "optional" },
        { "target": "costItems", "action": "hide" }
      ]
    }
  ]
}
```

### 2.2 字段含义与默认值（全部可选，旧 schema 无需迁移）

| 层级 | 字段 | 类型 | 默认值 | 含义 / 约束 |
|---|---|---|---|---|
| 顶层 | `layout` | object | `{columns:1}` | 布局配置；非对象按缺省处理 |
| 顶层 | `layout.columns` | number | `1` | 每行字段数，**1~4**，非整数/越界按 `clampColumns` 钳制 |
| 顶层 | `fields` | Field[] | `[]` | 字段数组，顺序即渲染顺序 |
| 顶层 | `rules` | Rule[] | `[]` | 联动规则，数组顺序 = 执行优先级 |
| 字段 | `key` | string | — | 唯一标识；旧校验已要求非空白；本轮增加**重复 key 校验** |
| 字段 | `label` | string | `key` | 展示标签 |
| 字段 | `type` | enum | `TEXT` | 现有 8 种 + `RADIO` + `CHECKBOX`；未知类型渲染为只读纯文本 |
| 字段 | `required` | boolean | `false` | 静态必填；可被 `required`/`optional` 动作覆盖 |
| 字段 | `span` | `'auto' \| 'full'` | `'auto'` | `full` = `grid-column: 1 / -1`；其它值等同 `auto` |
| 字段 | `options` | string[] | `[]` | SELECT/RADIO/CHECKBOX 选项；保存时要求非空、无重复 |
| 字段 | `defaultValue` | any | 无 | 仅 TEXT/AMOUNT/DATE/SELECT/RADIO/CHECKBOX 生效（**与 PRD P0-3.1 一致，TEXTAREA/USER/DEPT/ATTACHMENT 不显示该项**）；CHECKBOX **必须数组**；DATE 固定 `YYYY-MM-DD` |
| 字段 | `placeholder` | string | `''` | 输入类控件灰色提示 |
| 字段 | `tip` | string | `''` | 标签后 `?` 图标 + `el-tooltip`（**非常驻文字**） |
| 字段 | `min` / `max` | number | 无 | 仅 AMOUNT 使用，沿用现状 |
| Rule | `id` | string | 自动生成 | `r_<timestamp>_<random>`；重复 id 保存时拒绝 |
| Rule | `when` | `{field,op,value}` | — | 单条件，不支持 AND/OR |
| Rule | `when.field` | string | — | 必须指向存在的字段 key |
| Rule | `when.op` | enum | — | `eq` / `ne` / `contains` / `empty` / `notEmpty` |
| Rule | `when.value` | any | `null` | 比较值；`empty/notEmpty` 忽略 |
| Rule | `then` | Action[] | — | 至少 1 个动作 |
| Action | `target` | string | — | 必须指向存在的字段 key |
| Action | `action` | enum | — | `show` / `hide` / `required` / `optional` / `setValue` |
| Action | `value` | any | `undefined` | 仅 `setValue` 需要；CHECKBOX 必须为数组 |

### 2.3 规则语义契约（**前后端共用，同一条规则判定必须一致**）

**归一化 / 空值判定（两端同构）**

```
canon(v):
  null/undefined        -> "∅"
  Array                 -> "[" + join(map(canon), "|") + "]"
  Number                -> 去掉尾随零的十进制字符串（Java: BigDecimal.stripTrailingZeros().toPlainString()）
  其它                  -> String(v).trim()

isEmpty(v):  v == null  ||  canon(v) == ""  ||  (Array 且 length == 0)
注意：数字 0、布尔 false **不算空**
```

**5 个操作符**

| op | 判定（按条件字段 type 分派） |
|---|---|
| `eq` | `canon(actual) === canon(when.value)`；数组按完整序列比较（**顺序敏感**），成员判断请用 `contains` |
| `ne` | `!eq` |
| `contains` | CHECKBOX（或 actual 为数组）：数组任一元素 `canon` 相等；SELECT / RADIO：`eq`；TEXT / TEXTAREA / 其它标量：子串包含 `canon(actual).includes(canon(value))` |
| `empty` | `isEmpty(actual)`，忽略 `when.value` |
| `notEmpty` | `!isEmpty(actual)`，忽略 `when.value` |
| 未知 op | **整条规则跳过**（fail-safe，两端一致） |

**5 个动作**

| action | 效果 |
|---|---|
| `show` | `visible[target] = true` |
| `hide` | `visible[target] = false` |
| `required` | `required[target] = true` |
| `optional` | `required[target] = false` |
| `setValue` | 按 `coerce(value, field.type)` 写入：CHECKBOX 标量→`[标量]`、null/空串→`[]`、数组→副本；AMOUNT 数字串→Number；DATE/TEXT/SELECT/RADIO→原样（旧库 TEXTAREA 降级亦按原样）；USER/DEPT/ATTACHMENT/未知类型→**忽略该动作** |
| 未知 action | 忽略该动作，不影响其它动作 |

**执行语义（顺序执行、后覆盖前）**

- 规则按 `rules` 数组顺序遍历；同一 `then` 内动作也按序执行 → 后写入的覆盖先写入的（对同一 target 的同一维度）。
- 状态维度彼此独立：`visible`（默认 `true`）、`required`（默认 `field.required === true`）、`data`（表单值的临时副本）。
- `setValue` 影响后续规则的**条件求值**（前端写入真实表单，后端只写内存副本）。
- 条件字段不在 `allowedKeys` → **整条规则跳过**；动作目标不在 `allowedKeys` → **该动作忽略**。
- 循环防护：**最多 4 轮**，每轮结束计算指纹；指纹重复或状态不再变化即停止（详见 §4.2）。

### 2.4 求值算法（前后端同构伪代码）

```
function evaluate(schema, values, allowedKeys):
    state = {
        visible : Map(k -> true),
        required: Map(k -> !!field(k).required),
        data    : clone(values)              // 前端=浅拷贝每个数组；后端=LinkedHashMap 副本
    }
    seen = Set()
    for pass in 0..3:                        // MAX_PASSES = 4
        before = fingerprint(state)          // 按 fields 顺序拼接 visible/required/data，稳定序列化
        if seen.has(before): break            // 循环依赖防护（振荡检测）
        seen.add(before)

        for rule in schema.rules:             // 严格按数组顺序
            if not allowedKeys.has(rule.when.field): continue
            if not evalOp(rule.when, state.data, fieldType(rule.when.field)): continue
            for action in rule.then:          // 严格按数组顺序
                if not allowedKeys.has(action.target): continue
                apply(action, state)          // show/hide/required/optional/setValue

        if fingerprint(state) === before: break   // 到达不动点
    return state

effectiveRequiredKeys = [ f.key for f in schema.fields
                          if state.required[f.key] && state.visible[f.key] && allowedKeys.has(f.key) ]
```

> **后端差异仅一处**：`apply(setValue)` 只改 `state.data`（内存副本），**绝不回写数据库、不改变响应**；前端则同时把值写进 `modelValue`（因为填表人需要看到预填结果）。除此之外算法逐字同构。

---

## 3. 兼容性策略

| 场景 | 策略 |
|---|---|
| **旧 schema 无 `layout`** | `clampColumns(undefined) = 1` → 单列；设计器打开不报错，保存时补写 `layout:{columns:1}` 即升级 |
| **无 `span` / 非法 span** | 等同 `auto` |
| **无 `rules` / rules 非数组** | `[]`，不执行联动 |
| **无 `defaultValue` / `placeholder` / `tip`** | 空字符串 / 不预填；不改变已有值 |
| **`schemaJson` 解析失败** | `normalizeSchema()` 返回 `{layout:{columns:1}, fields:[], rules:[]}`；渲染空态、不白屏；后端 `FormService` 仍按 `W_FORM_INVALID` 拒绝入库 |
| **`formSchema` 是对象还是字符串** | `FormRenderer` **两者都收**（修复 §0.1 的 P0 缺陷）；后端 `InstanceQueryService` 不动 schema 类型 |
| **未知 `type`** | 渲染端按**只读纯文本**展示已有值（`{{ display(value) }}`），不套任何输入控件；规则中该类型不参与 `setValue`；`validateSchema` 对新保存的未知 type **拒绝**并给可读提示（双保险：旧脏数据可看，新数据不可写） |
| **未知 `op` / `action`** | 运行时忽略（op → 跳整条规则，action → 跳单动作）；保存时 `validateSchema` 拒绝 |
| **未知新增属性** | 前后端一律忽略，不报错（宽松校验） |
| **CHECKBOX 旧值非数组** | 统一 `coerceCheckbox(v)`：数组→副本；null/`''`→`[]`；其它标量→`[v]`。三个时机：表单初始化、默认值填充、规则 `setValue`；后端复核前对 `candidate` 同样归一化（**只改内存副本，不回写旧数据**） |
| **空字段缺 key** | 见 §5.5：服务端补齐可见空字段的 `null`，前端 `visibleKeys` 精确；不补齐的旧响应退化为"有值字段可见"，不报错 |
| **字段级权限** | `FieldPermissionEvaluator` **零改动**；所有新增逻辑通过调用它的 `filterForView/filterForEdit` 获得键集 |
| **接口契约** | `mfp-api` diff 为空；`api/index.ts` 零改动；请求路径/入参/出参结构不变 |

---

## 4. 前端设计

### 4.1 公共组件 `FormRenderer.vue`

**定位**：三个渲染页唯一的字段渲染实现。承载归一化、权限可见性、分栏 Grid、控件分支、默认值、placeholder、tip tooltip、联动执行。

**Props**

| prop | 类型 | 默认 | 说明 |
|---|---|---|---|
| `schema` | `string \| object` | `'{}'` | 兼容 `schemaJson` 字符串与后端已解析 Map；内部 `normalizeSchema` |
| `modelValue` | `Record<string, any>` | 必填 | **父级 reactive 对象**；组件写入其属性，**不替换对象本身**（与 `TaskDetail` 现有 `formData: form` 提交方式一致） |
| `mode` | `'edit' \| 'readonly'` | `'edit'` | 只读态禁用所有输入、不显示必填星号、不执行 `setValue` |
| `visibleKeys` | `string[] \| undefined` | `undefined` | 显式权限键集；不传则取 `Object.keys(modelValue)`（后端已补 null，见 §5.5） |
| `emptyText` | `string` | `'本节点无需填写表单'` | 空态文案 |

**Emits**

| emit | payload | 说明 |
|---|---|---|
| `field-change` | `{ key: string, value: any }` | 用户编辑或规则 `setValue` 写入后触发；页面可埋点，不参与提交裁决 |
| `effective-required-change` | `string[]` | 有效必填 key 列表变化（供页面展示"必填项"提示，非提交拦截） |

**Slots**

| slot | scope | 说明 |
|---|---|---|
| `#field-{key}` | `{ field, value, setValue, mode }` | 按字段 key 覆写渲染（预留给页面级定制；V1.2 三个页面都不用） |
| `#empty` | — | 自定义空态 |

**Expose**

| 方法 | 说明 |
|---|---|
| `applyDefaults(overwrite = false)` | 对 `modelValue` 中 `null/undefined` 的字段按 `defaultValue` 预填；CHECKBOX 深拷贝；`overwrite=false` 时不覆盖服务端已有值 |
| `getState()` | 返回 `{ visibleKeys, hiddenKeys, effectiveRequired }`，调试与联调用 |
| `normalizedColumns()` | 当前钳制后的列数 |

**模板要点**

```
<div class="fr-grid" :style="{'--fr-cols': columns}">
  <div v-for="f in renderFields" :key="f.key"
       class="fr-cell" :class="{'fr-cell--full': f.span === 'full'}"
       v-show="visibleSet.has(f.key)">
    <el-form-item :required="mode==='edit' && requiredSet.has(f.key)" :prop="f.key">
      <template #label>
        {{ f.label }}
        <el-tooltip v-if="f.tip" :content="f.tip" placement="top">
          <el-icon class="fr-tip"><QuestionFilled /></el-icon>
        </el-tooltip>
      </template>
      <!-- 控件分支：AMOUNT / TEXT / TEXTAREA / DATE / SELECT / RADIO / CHECKBOX / 未知→只读文本 -->
    </el-form-item>
  </div>
</div>
```

- `renderFields` = 归一化后的 `fields`，**先按 `visibleSet`（权限 ∩ 联动）过滤**，再进 Grid；权限裁剪字段根本不进 DOM。
- `v-show` 也可行，但会留下 DOM 节点；验收 ⑤ 要求"DOM 中不出现空占位节点" → 用 `v-if` 过滤数组。
- CHECKBOX 用 `el-checkbox-group v-model="toArray(modelValue[f.key])"`；由于数组需保持响应式，写入时用 `modelValue[key] = [...newVal]`（**替换数组引用**，触发 watch）。
- `mode==='readonly'` 时用 `<span>` 展示（`Array.isArray → join('、')`，与 `InstanceDetail` 现有一致）。

### 4.2 `useFormRules.ts` composable

```ts
export interface RuleState {
  visible: Map<string, boolean>
  required: Map<string, boolean>
  data: Record<string, any>          // 临时副本（前端会把它写回 modelValue）
}
export function useFormRules(options: {
  schema: Ref<NormalizedSchema>
  modelValue: Record<string, any>
  visibleKeys: Ref<string[]>
  enabled: Ref<boolean>              // readonly 时 false
  onEffectiveRequired?: (keys: string[]) => void
}): {
  run: () => RuleState
  state: Ref<RuleState>
  dispose: () => void
}
```

**watch 时机**

1. `watch(() => props.modelValue, schedule, { deep: true, flush: 'post' })` —— 用户改值、规则 `setValue` 都走这里；`flush:'post'` 把同一 tick 内的多次赋值合并成一次。
2. `watch([schema, visibleKeys, enabled], schedule)` —— schema 切换或权限键集变化时重算。
3. `schedule()`：置 `dirty=true`，`nextTick(run)` 合并多次触发。
4. `run()`：
   - `enabled=false`（只读）→ 直接返回空状态，不写值；
   - `applying = true` → 计算 → **setValue 仅在 `canon(old) !== canon(next)` 时写回**（避免自触发）→ 更新 `visible/required` ref → `applying = false`（`try/finally`）；
   - watch 回调开头 `if (applying) return`。
5. 初始 `onMounted(run)`；`onUnmounted(dispose)` 停止 watcher。

**循环依赖防护（与后端同参）**

- `MAX_PASSES = 4`；每轮算 `fingerprint(state)`（按 fields 顺序稳定拼接）。
- `seen` 集合：指纹重复立刻 break（A→B→A 的振荡）。
- `write-only-if-changed`：值没变就不写、不触发 watch。
- 三重保险保证：无死循环、前后端结果一致、最坏情况下 4 轮后冻结在一个确定状态。达到上限时前端 `console.debug` 一条提示（不打扰用户），后端无副作用。

### 4.3 分栏画布与补位

**共用布局函数**（`formSchema.ts`）：

```ts
export const MAX_COLUMNS = 4
export function clampColumns(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? Math.min(MAX_COLUMNS, Math.max(1, Math.floor(n))) : 1
}
export function gridStyle(columns: number) {
  return { '--fr-cols': String(columns) }
}
```

```css
.fr-grid, .fd-canvas-grid {
  display: grid;
  grid-template-columns: repeat(var(--fr-cols), minmax(0, 1fr));
  grid-auto-flow: row dense;   /* 裁剪/隐藏后自动补位，不留空列 */
  gap: 12px 16px;
}
.fr-cell--full, .fd-field--full { grid-column: 1 / -1; }
.fr-grid :deep(.el-select), .fr-grid :deep(.el-date-picker) { width: 100%; }
```

- **设计器画布**与 `FormRenderer` 调用同一个 `gridStyle()`，所以预览与运行排布一致。
- 字段卡片仍可点选编辑；卡片右上角上移/下移/删除沿用现状。
- **`span=full` 排布**：`grid-column:1/-1` 强制整行；其前后的 `auto` 字段由 `dense` 回填前一行空位（符合"剩余字段自动补位"）。
- **执行顺序**：`字段 ∈ visibleKeys`（权限裁剪）→ `rules 更新 visible/required` → `filter → Grid`。规则**只能把已可见字段隐藏/再显示**，永远不能把不在 `visibleKeys` 中的字段加回来。

### 4.4 联动规则编辑 UI（`RuleEditor.vue`）

不用纯 JSON，采用"规则卡片 + 下拉"：

```
┌ 规则 1 ──────────────────────────────────────────────┐
│ 当 [字段 ▼ applyType] [操作符 ▼ 等于] [值 ▼ 差旅]      │
│ 则 [目标 ▼ city] [动作 ▼ 显示]          [删除动作]     │
│    [目标 ▼ city] [动作 ▼ 设为必填]      [删除动作]     │
│    [＋ 添加动作]                                       │
│                       [上移] [下移] [删除规则]         │
└──────────────────────────────────────────────────────┘
[＋ 新增规则]
```

- **字段下拉**：从当前 `fields` 生成 `{label: '申请类型', value: 'applyType'}`，与画布实时同步；字段被删时规则里悬空 target 在 UI 标红并阻止保存。
- **操作符下拉**：固定 5 项中文标签（等于 / 不等于 / 包含 / 为空 / 不为空）；选 `empty/notEmpty` 时隐藏"值"输入。
- **值输入按条件字段类型切换**：SELECT/RADIO → `el-select` 单选；CHECKBOX → `el-select` 单选（`contains` 的是某一项）；TEXT/TEXTAREA → `el-input`；AMOUNT → `el-input-number`；DATE → `el-date-picker value-format="YYYY-MM-DD"`。
- **动作下拉**：固定 5 项（显示 / 隐藏 / 必填 / 选填 / 设置值）；选 `setValue` 才显示值输入；CHECKBOX 目标 → `el-select multiple`（产出数组）；AMOUNT → `el-input-number`；DATE → 日期选择器。
- **排序**：规则顺序即 UI 卡片顺序；上移/下移直接交换数组元素；保存时原样写入 `schema.rules`。
- **id 生成**：`r_${Date.now()}_${Math.random().toString(36).slice(2,6)}`。
- **即时校验提示**：op 与字段类型不兼容（如 AMOUNT 配 `contains`）、target 不存在、CHECKBOX 的 setValue 非数组 → 卡片内红字；后端 `validateSchema` 仍做权威校验。

### 4.5 三个渲染页接入方式

| 页面 | 接入 | 说明 |
|---|---|---|
| `TaskDetail.vue` | `<FormRenderer ref="renderer" :schema="data.formSchema" :model-value="form" :mode="editable ? 'edit' : 'readonly'" />` | `load()` 中 `Object.assign(form, data.formData)` 后调 `renderer.applyDefaults()`。提交三处（`taskComplete` / `taskSaveDraft` / `surveySubmit`）**保持原样传 `form`**，不改 `api/index.ts`。**问卷填写也在这里**（`isSurvey` + `doSurveySubmit`）。 |
| `InstanceDetail.vue` | `<FormRenderer :schema="data.formSchema" :model-value="displayForm" mode="readonly" empty-text="暂无数据或无权查看任何字段" />` | `displayForm` 由 `data.formData` 归一化（CHECKBOX 转数组）；字段 label 用 schema 的 `label`，替代当前直接展示 key。保留原审批轨迹/操作按钮。 |
| `SurveyList.vue` | 发送向导第 1 步每行增加「预览表单」按钮 → 弹窗 `formDetail(row.id)` → `<FormRenderer :schema="detail.schema" :model-value="previewForm" mode="readonly" />` | **实测该文件不负责填写**。用现有 `formDetail` 做只读预览，满足"三页都引用 FormRenderer"且给设计者闭环；真实问卷填写继续走 `TaskDetail`（无需新接口）。 |

> 若产品坚持"SurveyList 必须可填写"，需另立需求：新增"我的问卷"页签 + 复用 `TaskDetail` 路由（`/todo/task/:taskId`），仍可用现有 `taskDetail/surveySubmit` 接口，本轮不做。

---

## 5. 后端设计

### 5.1 `FormService.validateSchema()` 扩展（宽松校验，旧 schema 100% 通过）

**保留**现有 `fields` 数组 + `key` 非空白校验；在其后追加（fast-fail，第一条错误即抛 `BizException(W_FORM_INVALID, 可读提示)`）：

| 序 | 校验 | 失败提示 |
|---|---|---|
| 1 | `layout` 若存在必须是对象；`layout.columns` 若存在必须是整数且 `1<=n<=4` | `layout.columns 必须为 1~4 的整数` |
| 2 | `fields` 内 `key` 不得重复 | `字段标识 key 重复：xxx` |
| 3 | `type` 若存在必须在 `TEXT/TEXTAREA/AMOUNT/DATE/SELECT/RADIO/CHECKBOX/USER/DEPT/ATTACHMENT` 内；**未知 type 拒绝保存**（旧库脏数据仍由渲染端 fail-safe 展示） | `字段 xxx 的控件类型不受支持` |
| 4 | SELECT/RADIO/CHECKBOX 的 `options` 必须是非空字符串数组且无重复；其它类型有 options 也不报错 | `字段 xxx 的选项不能为空 / 存在重复` |
| 5 | CHECKBOX 的 `defaultValue` 若存在必须是数组 | `字段 xxx 的默认值必须是数组` |
| 6 | `span` 若存在必须是 `auto` 或 `full` | `字段 xxx 的 span 只能为 auto 或 full` |
| 7 | `rules` 若存在必须是数组；每条 rule：`id` 可缺省但不得重复；`when` 为对象且 `field` 存在于字段 key 集合、`op` ∈ 5 种；`then` 非空数组，每个 action 的 `target` 存在、`action` ∈ 5 种 | `规则 #n 引用了不存在的字段 xxx` / `规则 #n 的操作符非法` |
| 8 | `contains` 只允许 TEXT/TEXTAREA/SELECT/RADIO/CHECKBOX；`setValue` 只允许 TEXT/AMOUNT/DATE/SELECT/RADIO/CHECKBOX（与 `defaultValue` 支持范围一致），且 CHECKBOX 的 `value` 必须是数组 | `规则 #n 的 contains 不支持该字段类型` |
| 9 | 其它未知属性（无论层级）**一律忽略** | — |

> 校验规则常量（OPS / ACTIONS / TYPES）从 `FormRuleEvaluator` 的静态集合引用，`FormService` 不重复定义 —— 一份语义，两处使用。

### 5.2 提交时必填复核的挂载点

**调用链与请求体（已实测确认）**

| 提交口 | 请求体 | 现有落库路径 | 本轮挂载 |
|---|---|---|---|
| `POST /api/web/wf/forms` / `PUT /forms/{id}` | `FormDefinition.schemaJson` | `FormService.create/save` | 只做 §5.1 schema 校验（无表单值） |
| `POST /api/web/wf/instances`（发起） | `{procKey, title, formData:{...}}` | `WorkflowEngine.startInstance → saveFormData` | **新增** `verifyRequired` |
| `POST /tasks/{id}/complete`（同意） | `{action, opinion, formData:{...}, ...}` | `engine.completeTask → mergeFormData` | **新增** `mergeFormData(..., enforceRequired=true)` |
| `POST /tasks/{id}/complete`（SAVE）/ `/tasks/{id}/save` | 同上 / `Map` | `mergeFormData` | `enforceRequired=false`（草稿允许不完整） |
| `POST /tasks/{id}/survey-submit` | `Map<String,Object>` | `SurveyService.submitSurvey → engine.createFormData` | **新增** `verifyRequired` + 补 `filterForEdit` |

**核心实现：`WorkflowEngine.mergeFormData` 增加 `enforceRequired` 参数**

```java
Map<String,Object> current = loadStored(fd);
Map<String,Object> allowed = FieldPermissionEvaluator.filterForEdit(perms, incoming, rel, dropped);
Map<String,Object> candidate = new LinkedHashMap<>(current);
candidate.putAll(allowed);                       // 必填看“合并后”的值，兼容分节点补填

if (enforceRequired) {
    FormRuleEvaluator.verifyRequired(schemaOf(def), candidate,
                                     visibleKeysOf(schema, perms, rel),
                                     editableKeysOf(perms, rel));
    // 内部 evaluate() 用 candidate；失败抛 BizException(W_FORM_INVALID, "以下字段为必填：...")
}
current.putAll(allowed);                          // 通过后才落库
```

- `completeTask` 的 `AGREE` 分支传 `true`；`SAVE` 分支、`saveDraft()` 传 `false`。
- `startInstance()` 在 `saveFormData` 前调 `verifyRequired`（首节点 schema = `def.formId`）。
- `SurveyService.submitSurvey()` 在 `createFormData` 前：先用 `filterForEdit` 过滤（**evaluator 零改动**），再 `verifyRequired`；这样问卷提交不能绕过必填与字段权限。

**键集来源（全部通过调用既有 evaluator，不改它）**

```java
LinkedHashMap<String,Object> seed = new LinkedHashMap<>();
for (FormField f : schema.fields) seed.put(f.key, null);   // 值无关，evaluator 按 key 迭代
visibleKeys  = FieldPermissionEvaluator.filterForView (perms, seed, rel).keySet();
editableKeys = FieldPermissionEvaluator.filterForEdit(perms, seed, rel, null).keySet();
```

- **规则求值的 `allowedKeys` = `visibleKeys`**（与前端 `Object.keys(modelValue)` 一致）。
- **必填裁决集合 = `effectiveRequiredKeys ∩ visibleKeys ∩ editableKeys`**：对当前用户"可见但不可编辑"的字段不判必填（他无法修正），前端仍可显示星号（前端不做提交拦截，唯一裁决在后端）。

### 5.3 隐藏字段 required 的明确处理策略（关键）

> 铁律：**显示/隐藏不做后端镜像**；但被隐藏字段的静态 `required=true` 不能误判为必填。

1. 后端 `FormRuleEvaluator.evaluate()` 在**内存中**计算 `visible` 状态（默认 `true`，被 `show/hide` 按顺序覆盖）。
2. `verifyRequired()` 只把 `required[k] && visible[k] && k ∈ visibleKeys ∩ editableKeys && isEmpty(data[k])` 的字段列为缺失。
3. `false` 分支的优先级高于 schema 静态 `required`：**只要最终 `visible=false`，无论 schema `required` 是否为 true、也无论是否曾触发 `required` 动作，一律跳过必填**。
4. 该 `visible` 状态：**不落库、不进入响应、不参与 `filterForView/filterForEdit`、不改变任何业务数据** —— 不是行为镜像，只是必填复核的一个判据。
5. 前端同样计算 `visible`，用于 DOM 渲染与星号展示；两端算法同构（§2.4），所以"前端隐藏的字段，后端也认为它隐藏（在必填意义上）"。
6. `setValue` 在后端只写 `state.data` 临时副本，用于让链式条件（A→B→C）与前端判定一致；**副本永不持久化**。

### 5.4 字段权限红线：执行顺序

```
① 服务端 filterForView （FieldPermissionEvaluator，零改动）
      ↓ formData 中无权字段被剔除；InstanceQueryService 补“可见空字段=null”
② 前端 visibleKeys = Object.keys(modelValue)
      ↓ 不在此集合的字段不渲染、不进 Grid、不进规则
③ 布局补位（CSS Grid dense）
      ↓
④ 联动求值（useFormRules / FormRuleEvaluator，allowedKeys = visibleKeys）
      ↓ show/hide 只在可见集合内切换；目标被裁剪 → 动作忽略
⑤ 必填复核（仅后端，且再与 editableKeys 取交集）
```

**不可复活 guarantees**：
- 条件字段被裁剪 → 整条规则跳过（不会出现"用不可见字段触发可见字段变化"）。
- 动作目标被裁剪 → 动作忽略（`show` 不能让被裁剪字段重回 DOM；`setValue` 不能给无权字段写值）。
- `filterForEdit` 仍在落库前执行，即使前端伪造了被裁剪字段的值也会被丢弃。
- `FieldPermissionEvaluator.java` 文件 diff 必须为空（验收项）。

### 5.5 `InstanceQueryService` 可见空值补齐（不改契约）

**问题**：`formData` 只含有值的 key，空字段也缺 key；前端无法区分"不可见"与"可见但为空"。

**解法**（只改 `InstanceQueryService` 内部装配，不动 schema、不动出参结构、不动接口）：

```java
private Map<String,Object> viewDataWithKeys(instance, node, data, viewerId, schemaMap) {
    Map<String,Object> seed = allFieldKeysWithNull(schemaMap);              // {k1:null, k2:null...}
    Map<String,Object> visible = FieldPermissionEvaluator.filterForView(
            node == null ? null : node.getFieldPerm(), seed, relationOf(viewerId));
    Map<String,Object> result = new LinkedHashMap<>(engine.viewData(instance, node, data, viewerId));
    for (String k : visible.keySet()) result.putIfAbsent(k, null);          // 只补“可见但无值”
    return result;
}
```

- 用于 `taskDetail()` 与 `instanceDetail()`；`formSchema` 字段**原样返回**（仍是 Map）。
- 响应 JSON 的 key 集合不变（仍是 `formData`），仅其值 map 增加 `null` 项；旧前端（如 `InstanceDetail` 原实现）显示 `—`，行为不变。
- 若产品对"出参零改动"采取最严格解释（连 null 补齐也不接受），退路是前端按 `Object.keys(modelValue) ∪ keysWithDefaultValue` 推断可见集，代价是"可见且无默认值且无值"的字段会被误隐藏（见 §12 U1）。

---

## 6. 数据结构与接口（Class Diagram）

```mermaid
classDiagram
    class FormSchema {
        +layout: LayoutDef
        +fields: FormField[]
        +rules: RuleDef[]
        +raw: string|object
    }
    class LayoutDef {
        +columns: number = 1
    }
    class FormField {
        +key: string
        +label: string
        +type: FieldType
        +required: boolean = false
        +span: auto|full = auto
        +options: string[]
        +defaultValue: any
        +placeholder: string
        +tip: string
        +min: number
        +max: number
    }
    class RuleDef {
        +id: string
        +when: WhenDef
        +then: ThenAction[]
    }
    class WhenDef {
        +field: string
        +op: eq|ne|contains|empty|notEmpty
        +value: any
    }
    class ThenAction {
        +target: string
        +action: show|hide|required|optional|setValue
        +value: any
    }
    class formSchema_utils {
        <<module>>
        +MAX_COLUMNS: number = 4
        +normalizeSchema(raw) FormSchema
        +clampColumns(v) number
        +coerceCheckbox(v) any[]
        +coerceDefault(v, type) any
        +gridStyle(columns) object
        +canon(v) string
    }
    class useFormRules {
        <<composable>>
        +state: Ref~RuleState~
        +run() RuleState
        +dispose() void
        -evaluate(schema, values, allowedKeys) RuleState
        -fingerprint(state) string
    }
    class RuleState {
        +visible: Map~string,boolean~
        +required: Map~string,boolean~
        +data: Record~string,any~
    }
    class FormRenderer {
        <<VueComponent>>
        +schema: string|object
        +modelValue: Record~string,any~
        +mode: edit|readonly
        +visibleKeys: string[]
        +applyDefaults(overwrite) void
        +getState() RuleState
        +emit field-change
    }
    class FieldPropertyPanel {
        <<VueComponent>>
        +field: FormField
        +onSpan(value) void
        +onDefaultValue(value) void
    }
    class RuleEditor {
        <<VueComponent>>
        +rules: RuleDef[]
        +fields: FormField[]
        +addRule() void
        +moveRule(i, d) void
    }
    class FormDesigner {
        <<VuePage>>
        +form: FormDefinition
        +fields: FormField[]
        +columns: number
        +buildSchema() string
    }
    class TaskDetail {
        <<VuePage>>
        +form: Record~string,any~
        +editable: boolean
        +doComplete(action) void
    }
    class InstanceDetail {
        <<VuePage>>
        +displayForm: Record~string,any~
    }
    class SurveyList {
        <<VuePage>>
        +previewForm: Record~string,any~
        +showPreview(formId) void
    }
    class FormDefinition {
        +id: Long
        +formKey: string
        +schemaJson: string
        +status: string
    }
    class FormService {
        +validateSchema(schemaJson) void
        +create(form) FormDefinition
        +save(id, form) FormDefinition
        +publish(id, operator) FormDefinition
    }
    class FormRuleEvaluator {
        <<Java static>>
        +OPS: Set~String~
        +ACTIONS: Set~String~
        +MAX_PASSES: int = 4
        +evaluate(schema, values, allowedKeys) EvaluationResult
        +verifyRequired(schema, candidate, visibleKeys, editableKeys) void
        +canon(v) String
        +isEmpty(v) boolean
        +coerceCheckbox(v) List
    }
    class EvaluationResult {
        +hiddenKeys: Set~String~
        +effectiveRequiredKeys: Set~String~
        +virtualValues: Map~String,Object~
    }
    class FieldPermissionEvaluator {
        <<Java static, unchanged>>
        +canView(perm, rel) boolean
        +canEdit(perm, rel) boolean
        +filterForView(perms, data, rel) Map
        +filterForEdit(perms, data, rel, dropped) Map
    }
    class WorkflowEngine {
        +startInstance(...) ProcessInstance
        +completeTask(...) Task
        +saveDraft(...) void
        +mergeFormData(..., enforceRequired) Map
        +viewData(...) Map
    }
    class SurveyService {
        +submitSurvey(taskId, data, operator) void
    }
    class InstanceQueryService {
        +taskDetail(taskId, viewerId) Map
        +instanceDetail(instanceId, viewerId) Map
        -viewDataWithKeys(...) Map
    }

    FormSchema "1" *-- "1" LayoutDef
    FormSchema "1" *-- "0..*" FormField
    FormSchema "1" *-- "0..*" RuleDef
    RuleDef "1" *-- "1" WhenDef
    RuleDef "1" *-- "1..*" ThenAction
    FormDesigner ..> formSchema_utils : 构建/钳制
    FormDesigner *-- FieldPropertyPanel
    FormDesigner *-- RuleEditor
    FormRenderer ..> formSchema_utils : 归一化/布局
    FormRenderer ..> useFormRules : 实时联动
    useFormRules "1" *-- "1" RuleState
    TaskDetail *-- FormRenderer
    InstanceDetail *-- FormRenderer
    SurveyList *-- FormRenderer
    FormService ..> FormRuleEvaluator : 复用枚举常量
    FormService --> FormDefinition : 校验 schemaJson
    FormRuleEvaluator "1" ..> "1" EvaluationResult : 产出
    WorkflowEngine ..> FormRuleEvaluator : 提交必填复核
    SurveyService ..> FormRuleEvaluator : 问卷必填复核
    WorkflowEngine ..> FieldPermissionEvaluator : filterForEdit
    InstanceQueryService ..> FieldPermissionEvaluator : filterForView + 补 null
    SurveyService ..> FieldPermissionEvaluator : filterForEdit(新增调用)
```

## 7. 程序调用流程（Sequence Diagram）

```mermaid
sequenceDiagram
    autonumber
    participant D as 设计者/FormDesigner
    participant FS as FormService
    participant RE as FormRuleEvaluator
    participant IQ as InstanceQueryService
    participant FPE as FieldPermissionEvaluator(零改动)
    participant P as TaskDetail/InstanceDetail
    participant FR as FormRenderer
    participant UR as useFormRules
    participant WE as WorkflowEngine
    participant SS as SurveyService

    Note over D,FS: ① 设计保存：宽松校验
    D->>D: buildSchema() 写入 layout/fields(defaultValue/span/tip)/rules
    D->>FS: formCreate / formSave / formPublish(schemaJson)
    FS->>FS: 原有 fields+key 校验
    FS->>RE: 取 OPS/ACTIONS/TYPES 常量
    RE-->>FS: 枚举集合
    FS->>FS: 校验 columns 1~4、options 非空去重、target/when.field 存在、op/action 合法
    FS-->>D: 通过 / BizException(W_FORM_INVALID, 可读提示)

    Note over IQ,P: ② 读取：权限裁剪 → 可见空值补齐 → schema 原样
    P->>IQ: taskDetail(taskId) / instanceDetail(instanceId)
    IQ->>FPE: filterForView(perms, keySeed(null), rel)
    FPE-->>IQ: visibleKeys
    IQ->>IQ: formData = 已裁剪数据 + 可见空字段 null；formSchema 原样
    IQ-->>P: {formData, formSchema, ...}

    Note over P,UR: ③ 渲染：初始化 → 默认值 → 联动
    P->>FR: :schema="formSchema" :model-value="form"(Object.assign formData) :mode
    FR->>FR: normalizeSchema + clampColumns + coerceCheckbox
    FR->>FR: applyDefaults() 仅填 null/undefined
    FR->>UR: run(schema, form, visibleKeys=Object.keys(form))
    UR->>UR: 最多4轮；逐条规则 evalOp → apply show/hide/required/optional/setValue
    UR-->>FR: state(visible/required/data)，setValue 写回 form（仅值变化）
    FR-->>P: 按 Grid 渲染；裁剪/隐藏字段不进 DOM

    Note over P,WE: ④ 提交：服务端必填复核（AGREE / 发起 / 问卷）
    P->>WE: completeTask(AGREE, formData=form) / startInstance(formData)
    WE->>FPE: filterForEdit(perms, incoming, rel, dropped)
    FPE-->>WE: allowed (越权字段被丢弃)
    WE->>WE: candidate = stored + allowed
    WE->>RE: verifyRequired(schema, candidate, visibleKeys, editableKeys)
    RE->>RE: evaluate(): 同构算法 + setValue 仅写内存副本
    RE->>RE: 跳过 visible=false、被裁剪、不可编辑的字段
    RE-->>WE: 缺失字段 label 列表（空则通过）
    WE->>WE: 落库 candidate；写日志/推进流程
    WE-->>P: 成功 / BizException(W_FORM_INVALID)

    Note over P,SS: ⑤ 问卷提交（实测填写页是 TaskDetail）
    P->>SS: surveySubmit(taskId, form)
    SS->>FPE: filterForEdit(perms, data, rel, dropped) —— 本轮新增调用
    SS->>RE: verifyRequired(surveySchema, filtered, visibleKeys, editableKeys)
    RE-->>SS: 通过/缺失列表
    SS->>SS: createFormData → target=SUBMITTED → 全提交则办结
    SS-->>P: 成功 / BizException(W_FORM_INVALID)
```

---

## 8. 文件列表（新建 / 修改，相对项目根）

| # | 文件 | 动作 | 作用 |
|---|---|---|---|
| 1 | `mfp-web/src/utils/formSchema.ts` | 新建 | Schema 类型定义、`normalizeSchema`/降级、`clampColumns`、`coerceCheckbox`、`coerceDefault`、`canon`、`gridStyle` |
| 2 | `mfp-web/src/composables/useFormRules.ts` | 新建 | 规则求值器（4 轮上限 + 指纹防环）、watch 调度、setValue 写回与自触发抑制 |
| 3 | `mfp-web/src/components/FormRenderer.vue` | 新建 | 公共渲染组件：Grid 分栏、10 种控件分支、问号 tooltip、默认值、权限可见性、slots |
| 4 | `mfp-web/src/components/FieldPropertyPanel.vue` | 新建 | 字段属性面板：span、defaultValue、placeholder、tip、options、必填、数值范围 |
| 5 | `mfp-web/src/components/RuleEditor.vue` | 新建 | 可视化联动规则编辑（条件 + 5 动作 + 排序，非 JSON 编辑） |
| 6 | `mfp-web/src/views/wf/FormDesigner.vue` | 修改 | 表单级"每行字段数"(1~4 钳制)、Grid 画布、接入两个新组件、`buildSchema` 输出 layout/rules/新属性、修 `formCreate` 缺 import |
| 7 | `mfp-web/src/views/task/TaskDetail.vue` | 修改 | 接入 FormRenderer（含问卷填写态）、默认值初始化、保留三条提交调用 |
| 8 | `mfp-web/src/views/wf/InstanceDetail.vue` | 修改 | 接入 FormRenderer 只读态，用 schema label 替代原始 key |
| 9 | `mfp-web/src/views/wf/SurveyList.vue` | 修改 | 发送向导加"预览表单"弹窗接入 FormRenderer（只读） |
| 10 | `mfp-workflow/src/main/java/com/mfp/wf/engine/FormRuleEvaluator.java` | 新建 | 前后端同构规则求值、必填复核、CHECKBOX/空值/正则化工具、常量集合 |
| 11 | `mfp-workflow/src/main/java/com/mfp/wf/service/FormService.java` | 修改 | `validateSchema` 扩展（宽松校验 9 条） |
| 12 | `mfp-workflow/src/main/java/com/mfp/wf/service/WorkflowEngine.java` | 修改 | `mergeFormData(..., enforceRequired)`；AGREE/发起挂必填复核；草稿跳过 |
| 13 | `mfp-workflow/src/main/java/com/mfp/wf/service/SurveyService.java` | 修改 | 问卷提交补 `filterForEdit`（evaluator 不改）+ 必填复核 |
| 14 | `mfp-workflow/src/main/java/com/mfp/wf/service/InstanceQueryService.java` | 修改 | `viewDataWithKeys`：可见空字段补 null（schema 原样） |
| 15 | `mfp-workflow/src/test/java/com/mfp/wf/engine/FormRuleEvaluatorTest.java` | 新建 | 规则语义/循环/权限/CHECKBOX/必填豁免单测 + validateSchema 用例 |

**零改动清单（验收核对）**：`mfp-api/**`、`mfp-web/src/api/index.ts`、`FieldPermissionEvaluator.java`、`mfp-common/**`、Flyway/SQL、流程引擎节点流转逻辑。

---

## 9. 任务分解（有序，≤5 个任务，每任务 3 文件）

| 任务 | 名称 | 源文件（3 个） | 依赖 | 可并行组 | 优先级 |
|---|---|---|---|---|---|
| **T01** | 前端规则内核与公共渲染器 | `mfp-web/src/utils/formSchema.ts`（新）<br>`mfp-web/src/composables/useFormRules.ts`（新）<br>`mfp-web/src/components/FormRenderer.vue`（新） | — | **组 A**（与 T04 并行） | P0 |
| **T02** | 设计器分栏与可视化联动配置 | `mfp-web/src/views/wf/FormDesigner.vue`（改）<br>`mfp-web/src/components/FieldPropertyPanel.vue`（新）<br>`mfp-web/src/components/RuleEditor.vue`（新） | T01 | 组 B（与 T03 并行） | P0 |
| **T03** | 三个渲染页接入 FormRenderer | `mfp-web/src/views/task/TaskDetail.vue`（改）<br>`mfp-web/src/views/wf/InstanceDetail.vue`（改）<br>`mfp-web/src/views/wf/SurveyList.vue`（改） | T01 | 组 B（与 T02 并行） | P0 |
| **T04** | 后端 schema 校验 + 规则求值内核 | `mfp-workflow/.../engine/FormRuleEvaluator.java`（新）<br>`mfp-workflow/.../service/FormService.java`（改）<br>`mfp-workflow/src/test/.../FormRuleEvaluatorTest.java`（新） | — | **组 A**（与 T01 并行） | P0 |
| **T05** | 提交必填复核挂载与权限可见性补齐 | `mfp-workflow/.../service/WorkflowEngine.java`（改）<br>`mfp-workflow/.../service/SurveyService.java`（改）<br>`mfp-workflow/.../service/InstanceQueryService.java`（改） | T04 | 组 C | P0 |

**关键路径**：`T01 → T02/T03`（前端集成）与 `T04 → T05`（后端集成）两条并行链，最后联调。总任务数 **5**，关键路径长度 **3**（T01→T03 或 T04→T05）；T01 与 T04 可同日起工，T02/T03 与 T04/T05 可完全并行。

```mermaid
graph LR
    T01[T01 前端内核+FormRenderer] --> T02[T02 设计器增强]
    T01 --> T03[T03 三页接入]
    T04[T04 后端校验+规则内核] --> T05[T05 必填复核挂载]
    T02 --> INT[联调与回归]
    T03 --> INT
    T05 --> INT
    classDef p0 fill:#e8f0fe,stroke:#2563eb
    class T01,T02,T03,T04,T05 p0
```

**任务内部实施要点**

- T01：先写 `formSchema.ts` 的类型与 `canon`（附录 A 向量），再写 `useFormRules`，最后 `FormRenderer`；组件**不提交**任何数据，只改传入的 reactive 对象。
- T02：`FormDesigner` 的 `buildSchema()` 必须保留旧字段属性（min/max/options/tip）并新增 layout/rules；保存前本地调用 `clampColumns`。
- T03：`TaskDetail` 的三条提交调用**签名不变**；只在渲染层替换；`InstanceDetail` 的 `displayForm` 需 CHECKBOX 归一化。
- T04：先写测试向量（红），再写 `FormRuleEvaluator`（绿），最后扩展 `validateSchema`；`FormService` 从 evaluator 引用常量。
- T05：`mergeFormData` 增加 `enforceRequired` 参数，**默认 false**（保护其它调用方）；`startInstance`/`surveySubmit` 显式传 true。

---

## 10. 风险与规避

| # | 风险 | 规避 |
|---|---|---|
| R1 | **循环依赖**（A 影响 B、B 又影响 A，`setValue` 振荡） | `MAX_PASSES=4` + 指纹 seen 集合 + `write-only-if-changed`；两端同参；到达上限冻结在确定的第 4 轮状态，不抛错、不阻塞用户 |
| R2 | **CHECKBOX 值类型不一致**（旧值字符串 vs 新值数组；问卷统计已按 List 处理） | 三处统一 `coerceCheckbox`（初始化/默认值/setValue）；后端复核前同样归一化（内存副本）；`validateSchema` 拒绝非数组默认值；附录 A 向量覆盖 |
| R3 | **旧数据兼容**（无 layout/rules/span、脏 JSON、未知 type/op/action） | `normalizeSchema` 全兜底；渲染未知 type 为只读文本；未知 op 跳规则、未知 action 跳动作；validate 只拒新增非法数据，不追溯旧库 |
| R4 | **权限绕过**（联动复活字段、伪造 formData、问卷通道） | 求值 `allowedKeys` 来自 `FieldPermissionEvaluator`；裁剪目标动作忽略；落库前 `filterForEdit` 仍在；问卷提交补 `filterForEdit`；`FieldPermissionEvaluator.java` 零改动 + 既有越权单测必须全绿 |
| R5 | **隐藏字段 required 误判**（前端隐藏但后端判必填，或反之） | 后端仅做**必填用途**的内存可见性计算（不做行为镜像）；两端同构 `evaluate`；"最终 visible=false 一律跳过必填（优先级高于静态 required）"写入测试向量 |
| R6 | **PRD 与代码不符**：SurveyList 无填写功能 | 用"预览表单"弹窗满足组件复用；真实填写在 TaskDetail；§12 U2 请产品确认 |
| R7 | **`formSchema` Map 被 `safeJsonParse` 吞掉**（现有 P0 缺陷） | `FormRenderer` 接受 `string \| object`；T03 回归必须验证字段可见 |
| R8 | **`formCreate` 缺 import**（现有缺陷） | T02 修复并补"新建表单→保存→发布"回归 |
| R9 | **第 4 渲染点 Dashboard 硬编码** | 不在 V1.2 范围；记录为技术债，后续用同一 FormRenderer 收敛 |
| R10 | **构建基线未知**（V1.1 文档记录 node_modules 未安装） | 开发前先 `npm install && npm run build` 建立基线；后端 `mvn test` 基线 |
| R11 | **出参 null 补齐的解释分歧** | §5.5 给出退路方案；若产品要求字面零改动，走"默认值并集"降级并在 §12 U1 记录 |

---

## 11. 共享知识（给工程师的横切约定）

- **Schema 永远是可选字段**：读端一律 `normalizeSchema` 后再用，禁止直接访问 `schema.layout.columns`。
- **空值判定统一**：`null/undefined/''/[]` 为空；`0` 与 `false` 不为空。
- **数组比较统一**：`canon` 顺序敏感；成员判断用 `contains`，不用 `eq`。
- **`MAX_PASSES = 4`**：JS 与 Java 必须是同一个常量；指纹按 `fields` 顺序生成，禁止用对象键序遍历（Java 用 `LinkedHashMap`）。
- **前端不做提交拦截**：必填星号只是视觉；唯一裁决在后端 `verifyRequired`。
- **后端不镜像显示/隐藏**：`hiddenKeys` 只用于必填豁免，不持久化、不返回、不过滤数据。
- **权限集合生成方式**：`filterForView/filterForEdit(perms, keySeedWithNull, rel)`，值无关、只看 key；不改 evaluator 源码。
- **提交请求体不变**：`taskComplete` 仍是 `{action, opinion, formData, targetNodeId, transferTo}`；草稿/问卷仍是裸 `Map`。
- **错误提示**：schema 非法与必填缺失统一 `ErrorCode.W_FORM_INVALID(30007)`，消息带字段 label。
- **日期**：V1.2 `defaultValue`/`setValue` 的 DATE 仅固定 `YYYY-MM-DD`，不做"今天/本周一"动态值。
- **不新增依赖、不改 pom、不改数据库**。

## 12. 不明确事项与假设（Anything UNCLEAR）

| # | 事项 | 本设计假设 | 需确认 |
|---|---|---|---|
| U1 | "出参零改动"是否包含 `formData` 内补 `null` | 假设"结构不变"即可，补 null 是可见性所必需（§5.5） | 若要求字面零改动 → 走降级推断方案 |
| U2 | `SurveyList.vue` 被描述为"问卷填写" | 实测是管理页；本轮做只读预览，填写仍在 TaskDetail | 是否要在 SurveyList 增加"我的待办问卷"入口 |
| U3 | 发起流程（Dashboard）是否也要必填复核 | 本设计纳入（`startInstance`） | 若希望只管审批提交，可从 T05 摘除 |
| U4 | 草稿是否允许不完整 | 假设允许（`enforceRequired=false`） | 产品确认 |
| U5 | `contains` 对 SELECT 的语义 | 按 PRD Q3：等同 `eq`；TEXT 子串、CHECKBOX 成员 | 已写入契约，按此实现 |
| U6 | 未知 `type` 在 `validateSchema` 是拒绝还是放行 | 假设**新保存拒绝**（可读提示）+ 旧数据渲染降级；比"全程放行"更安全 | 若强调极端宽松可改为只 warn |
| U7 | Dashboard 第 4 渲染点 | 本轮不接入 | 是否纳入 V1.2 附加范围 |

---

## 附录 A：前后端共用测试向量（两端测试必须逐条一致）

| # | 场景 | 输入（schema 摘要 / values） | 期望（前端 / 后端） |
|---|---|---|---|
| V1 | 基础联动 | `when applyType eq '差旅'` → city show + required；values `{applyType:'差旅'}` | city 可见且必填；后端 `effectiveRequired` 含 city，缺值则拒绝 |
| V2 | 切回非命中 | values `{applyType:'办公'}`（无反向 hide 规则） | city 仍可见（默认 true）且仍必填 —— 设计者须显式配 `optional/hide`，UI 在新增规则时可提示 |
| V3 | 后覆盖前 | 规则1 city required，规则2 city optional | 最终选填；后端不判 city 必填 |
| V4 | 隐藏豁免 | schema city `required:true` + 规则 hide city | 前端不渲染；后端即使缺值也通过 |
| V5 | contains/CHECKBOX | values `{costItems:['交通','住宿']}`，`contains '住宿'` | 命中 |
| V6 | contains/TEXT | values `{remark:'差旅报销说明'}`，`contains '报销'` | 命中 |
| V7 | 空值 | `''`、`[]`、`null` → empty 命中；`0`、`false` → notEmpty 命中 | 两端一致 |
| V8 | 链式 setValue | 规则1 `A eq x → B setValue v`；规则2 `B eq v → C required`；values `{A:'x'}` | C 必填；后端内存副本 B='v'（**不落库**） |
| V9 | 循环防护 | 规则1 `A eq 1 → B setValue 2`；规则2 `B eq 2 → A setValue 1` | 4 轮内冻结，不卡死；两端 `effectiveRequired` 一致 |
| V10 | 权限裁剪 | visibleKeys 不含 `secret`；规则 `when secret eq 1 → city required` | 整条规则跳过；city 不被置必填 |
| V11 | 裁剪目标复活 | visibleKeys 不含 `secret`；规则 `A eq 1 → secret show/setValue` | 动作忽略；前端不渲染，后端不写值 |
| V12 | CHECKBOX 旧值 | values `{costItems:'交通'}` + setValue `['住宿']` | 先归一为 `['交通']`；setValue 后为 `['住宿']` |
| V13 | 旧 schema | `{"fields":[{"key":"x","label":"X","type":"TEXT"}]}` | columns=1，span=auto，rules=[]，无默认值，正常渲染 |
| V14 | 越界列数 | `layout.columns = 9` / `0` / `'3'` | 运行时钳制为 4 / 1 / 3；保存时 9、0 被 validateSchema 拒绝 |
| V15 | 未知枚举 | `op='gt'`、`action='disable'`、`type='RICH_TEXT'` | 运行时跳规则/跳动作/只读文本；新保存被拒 |

> 测试文件：`FormRuleEvaluatorTest.java`（后端）+ T01 内前端同向量的开发自测脚本（不引入测试框架，随组件交付一份 `useFormRules.spec` 说明文档即可，本轮不新增依赖）。
