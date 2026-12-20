"""给所有未设置空态的 el-table 补 empty-text，避免无数据时空白。"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / 'mfp-web' / 'src'

changed = []
for f in sorted((ROOT / 'views').rglob('*.vue')):
    src = f.read_text(encoding='utf-8')
    orig = src

    # 匹配 el-table 起始标签（可能跨行），排除已有 empty-text / #empty
    def add_empty(m: re.Match) -> str:
        tag = m.group(0)
        if 'empty-text' in tag or 'v-if' in tag and False:
            return tag
        if '</' in tag:
            return tag
        # 插到 <el-table 之后
        return tag.replace('<el-table', '<el-table empty-text="暂无数据"', 1)

    src = re.sub(r'<el-table\b[^<>]*>', add_empty, src, flags=re.S)
    if src != orig:
        f.write_text(src, encoding='utf-8')
        changed.append(str(f.relative_to(ROOT)))

print(f'updated {len(changed)} files')
for c in changed:
    print('  ', c)
