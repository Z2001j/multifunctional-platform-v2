"""V1.1 机械替换脚本：把 .vue 中的静态内联样式转为工具类，硬编码色值转为 token 变量。

用法：python tokenize.py
输出：
  - 原地修改 src/views/**/*.vue, src/layouts/*.vue
  - 生成 src/styles/utilities.extra.css（自动补充的原子类）
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / 'mfp-web' / 'src'

# 硬编码色值 → token 变量
COLOR_MAP = {
    '#2563EB': 'var(--mfp-color-primary)',
    '#1E40AF': 'var(--mfp-color-primary-700)',
    '#EFF6FF': 'var(--mfp-color-primary-bg)',
    '#16A34A': 'var(--mfp-color-success)',
    '#D97706': 'var(--mfp-color-warning)',
    '#DC2626': 'var(--mfp-color-danger)',
    '#6B7280': 'var(--mfp-color-text-secondary)',
    '#9CA3AF': 'var(--mfp-color-text-tertiary)',
    '#1F2937': 'var(--mfp-color-text-primary)',
    '#E5E7EB': 'var(--mfp-color-border)',
    '#F3F4F6': 'var(--mfp-color-border-light)',
    '#1E293B': 'var(--mfp-color-sidebar-bg)',
    '#CBD5E1': 'var(--mfp-color-sidebar-text)',
    '#334155': 'var(--mfp-color-sidebar-hover-bg)',
    '#2b3a52': 'var(--mfp-color-sidebar-divider)',
    '#94A3B8': 'var(--mfp-color-slate-400)',
    '#FEFCE8': 'var(--mfp-color-canvas-node-bg)',
    '#EAB308': 'var(--mfp-color-canvas-node-border)',
    '#FAFBFC': 'var(--mfp-color-bg-muted)',
    '#F5F7FA': 'var(--mfp-color-bg-page)',
    '#D1D5DB': 'var(--mfp-color-border-strong)',
    '#fff': 'var(--mfp-color-bg-card)',
    '#eee': 'var(--mfp-color-border-light)',
}

# 高频多声明模式 → 工具类组合
DECL_CLASS = {
    'width:100%': 'u-w-full',
    'flex:1': 'u-flex-1',
    'flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;': 'u-flex-1 u-ellipsis',
    'overflow:hidden;text-overflow:ellipsis;white-space:nowrap': 'u-ellipsis',
    'text-align:right': 'u-text-right',
    'text-align:center': 'u-text-center',
    'font-weight:600': 'u-font-semibold',
    'margin-top:8px': 'u-mt-2',
    'margin-top:12px': 'u-mt-3',
    'margin-top:4px': 'u-mt-1',
    'margin-top:3px': 'u-mt-1',
    'margin-bottom:12px': 'u-mb-3',
    'margin-bottom:16px': 'u-mb-4',
    'margin-bottom:8px': 'u-mb-2',
    'margin-bottom:6px': 'u-mb-1',
    'margin-left:8px': 'u-ml-2',
    'margin-left:6px': 'u-ml-1',
    'margin-right:16px': 'u-mr-4',
    'justify-content:flex-end': 'u-justify-end',
    'justify-content:flex-end;margin-top:12px': 'u-justify-end u-mt-3',
    'display:flex': 'u-flex',
    'display:flex;gap:10px': 'u-flex u-gap-10px',
    'display:flex;gap:12px': 'u-flex u-gap-3',
    'display:flex;gap:14px': 'u-flex u-gap-14px',
    'display:flex;align-items:center': 'u-flex u-items-center',
    'display:flex;justify-content:space-between': 'u-flex u-justify-between',
    'display:flex;align-items:center;gap:8px': 'u-flex u-items-center u-gap-2',
    'color:#DC2626': 'u-text-danger',
    'color:#D97706': 'u-text-warning',
    'color:#16A34A': 'u-text-success',
    'color:#2563EB': 'u-text-brand',
    'font-size:12px': 'u-text-sm',
    'font-size:13px': 'u-text-13px',
    'font-size:15px': 'u-text-15px',
}

SHORT = {
    'width': 'w', 'height': 'h', 'margin-top': 'mt', 'margin-bottom': 'mb',
    'margin-left': 'ml', 'margin-right': 'mr', 'padding': 'p',
    'padding-top': 'pt', 'padding-bottom': 'pb', 'padding-left': 'pl',
    'padding-right': 'pr', 'font-size': 'fs', 'font-weight': 'fw',
    'gap': 'gap', 'max-width': 'mw', 'min-width': 'nw', 'line-height': 'lh',
    'display': 'd', 'overflow': 'of', 'background': 'bg', 'color': 'c',
    'border-bottom': 'bb', 'text-align': 'ta', 'flex': 'flex',
}

# DECL_CLASS 中引用但 utilities.css 未定义的类，补进生成文件
MANUAL_EXTRA = {
    'u-w-full': 'width: 100%;',
    'u-gap-10px': 'gap: 10px;',
    'u-gap-14px': 'gap: 14px;',
    'u-text-13px': 'font-size: 13px;',
    'u-text-15px': 'font-size: 15px;',
    'u-text-brand': 'color: var(--mfp-color-primary);',
}

generated: dict[str, str] = dict(MANUAL_EXTRA)


def slug(prop: str, val: str) -> str:
    p = SHORT.get(prop, prop.replace('-', ''))
    v = val.strip().replace('#', 'h').replace('%', 'pct')
    v = re.sub(r'[^a-zA-Z0-9]', '-', v).strip('-')
    return f'u-{p}-{v}'


def css_value(val: str) -> str:
    out = val
    for hexv, var in COLOR_MAP.items():
        out = re.sub(re.escape(hexv), var, out, flags=re.I)
    return out


def decl_to_classes(decl_str: str) -> list[str]:
    decl_str = decl_str.strip().rstrip(';')
    normalized = decl_str.replace(' ', '')
    if normalized in DECL_CLASS:
        return DECL_CLASS[normalized].split()
    classes = []
    for part in decl_str.split(';'):
        part = part.strip()
        if not part or ':' not in part:
            continue
        prop, val = part.split(':', 1)
        prop, val = prop.strip(), val.strip()
        if not prop or not val:
            continue
        cls = slug(prop, val)
        classes.append(cls)
        generated[cls] = f'{prop}: {css_value(val)};'
    return classes


# 静态 style="..."（排除 :style / v-bind:style 与含表达式的）
STATIC_STYLE = re.compile(r'(?<![:@\w-])style="([^"]*)"')

changed_files = []
for f in sorted(list((ROOT / 'views').rglob('*.vue')) + list((ROOT / 'layouts').glob('*.vue'))):
    src = f.read_text(encoding='utf-8')
    orig = src

    def repl(m: re.Match) -> str:
        value = m.group(1)
        if any(ch in value for ch in '{}\'?'):
            return m.group(0)  # 动态表达式保留
        if '!' in value or not value.strip(' ;'):
            return ''
        classes = decl_to_classes(value)
        return ' class="' + ' '.join(classes) + '"' if classes else ''

    src = STATIC_STYLE.sub(repl, src)

    # 合并同一标签内重复 class 属性（原地替换后可能产生两个 class）
    def merge_classes(m: re.Match) -> str:
        tag = m.group(0)
        parts = re.findall(r'\bclass="([^"]*)"', tag)
        if len(parts) < 2:
            return tag
        merged = ' '.join(dict.fromkeys(' '.join(parts).split()))
        first = tag.find('class="')
        end = tag.find('"', first + 7)
        tag = tag[:first + 7] + merged + tag[end:]
        # 删除后续 class 属性
        rest = tag[first + 7 + len(merged) + 1:]
        rest = re.sub(r'\s+class="[^"]*"', '', rest)
        return tag[:first + 7 + len(merged) + 1] + rest

    src = re.sub(r'<[a-zA-Z][^<>]*>', merge_classes, src)

    # 剩余色值（含 <style> 块、:style 动态表达式）→ token
    for hexv, var in COLOR_MAP.items():
        src = re.sub(re.escape(hexv), var, src, flags=re.I)

    if src != orig:
        f.write_text(src, encoding='utf-8')
        changed_files.append(str(f.relative_to(ROOT)))

extra_file = Path(ROOT / 'styles' / 'utilities.extra.css')
lines = [
    '/** 由 tokenize.py 自动生成的补充工具类（V1.1 机械替换产物） */',
    '/* 禁止出现硬编码色值，颜色统一引用 tokens.css */',
    '',
]
for cls, decl in sorted(generated.items()):
    lines.append(f'.{cls} {{ {decl} }}')
extra_file.write_text('\n'.join(lines) + '\n', encoding='utf-8')

print(f'changed files: {len(changed_files)}')
for c in changed_files:
    print('  ', c)
print(f'generated classes: {len(generated)} -> utilities.extra.css')
