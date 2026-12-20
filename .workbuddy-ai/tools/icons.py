"""把剩余页面中的 emoji 替换为 AppIcon / CSS 圆点，并自动补 import。"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / 'mfp-web' / 'src'

ICON = '<AppIcon name="{}" class="u-mr-1" />'

REPL = {
    'views/employee/ChangeNoManage.vue': {
        '🔁 单个换工号': ICON.format('RefreshRight') + '单个换工号',
        '📚 批量换工号': ICON.format('Notebook') + '批量换工号',
        '⬇️ 下载 Excel 模板': ICON.format('Download') + '下载 Excel 模板',
    },
    'views/employee/EmployeeList.vue': {
        '📥 导入导出': ICON.format('Download') + '导入导出',
        '🔁 批量换工号': ICON.format('RefreshRight') + '批量换工号',
        'title="✅ 员工录入成功"': 'title="员工录入成功"',
    },
    'views/employee/ImportExport.vue': {
        '⬇️ 下载 Excel 模板': ICON.format('Download') + '下载 Excel 模板',
    },
    'views/msg/MessageCenter.vue': {
        '<span v-if="!row.read" class="u-text-brand">●</span>': '<span v-if="!row.read" class="u-dot u-dot-danger"></span>',
        '<span v-if="!row.read"  class="u-text-brand">●</span>': '<span v-if="!row.read" class="u-dot u-dot-danger"></span>',
    },
    'views/sys/SystemAdmin.vue': {
        '>✕</el-button>': '><AppIcon name="Close" /></el-button>',
    },
    'views/wf/DefinitionList.vue': {
        '>✕</el-button>': '><AppIcon name="Close" /></el-button>',
    },
    'views/wf/FormDesigner.vue': {
        '📎 附件上传（运行时）': ICON.format('Paperclip') + '附件上传（运行时）',
        '>▲</el-button>': '><AppIcon name="ArrowUp" /></el-button>',
        '>▼</el-button>': '><AppIcon name="ArrowDown" /></el-button>',
        '>✕</el-button>': '><AppIcon name="Close" /></el-button>',
    },
    'views/wf/ProcessDesigner.vue': {
        '<div class="n-name u-text-center" v-else>◆</div>': '<div class="n-name u-text-center" v-else><AppIcon name="Position" /></div>',
        "'✗ ' + e.item": "'未通过：' + e.item",
        "'校验全部通过 ✓'": "'校验全部通过'",
    },
}

for rel, pairs in REPL.items():
    f = ROOT / rel
    src = f.read_text(encoding='utf-8')
    orig = src
    for old, new in pairs.items():
        if old not in src:
            print(f'  WARN not found in {rel}: {old[:40]}')
        src = src.replace(old, new)

    # 补 AppIcon import（只在确有组件使用时）
    if '<AppIcon' in src and 'components/AppIcon.vue' not in src:
        depth = rel.count('/')
        prefix = '../' * depth + 'components/AppIcon.vue'
        marker = "<script setup lang=\"ts\">\n"
        src = src.replace(marker, marker + f"import AppIcon from '{prefix}'\n", 1)

    if src != orig:
        f.write_text(src, encoding='utf-8')
        print(f'updated {rel}')
