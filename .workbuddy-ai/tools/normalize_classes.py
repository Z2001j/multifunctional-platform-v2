"""把 tokenize.py 机械生成的类名换成语义化类名，并补充别名定义。"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / 'mfp-web' / 'src'

RENAME = {
    'u-d-flex': 'u-flex',
    'u-justifycontent-space-between': 'u-justify-between',
    'u-justifycontent-space-around': 'u-justify-around',
    'u-alignitems-center': 'u-items-center',
    'u-ta-right': 'u-text-right',
    'u-ta-center': 'u-text-center',
    'u-fw-600': 'u-font-semibold',
    'u-fw-700': 'u-font-bold',
    'u-fs-12px': 'u-text-sm',
    'u-fs-13px': 'u-text-13px',
    'u-fs-15px': 'u-text-15px',
    'u-fs-16px': 'u-text-md',
    'u-fs-17px': 'u-text-17px',
    'u-fs-18px': 'u-text-lg',
    'u-fs-20px': 'u-text-xl',
    'u-fs-22px': 'u-text-22px',
    'u-fs-32px': 'u-text-32px',
    'u-of-hidden': 'u-overflow-hidden',
    'u-textoverflow-ellipsis': 'u-ellipsis-text',
    'u-whitespace-nowrap': 'u-nowrap',
    'u-c-h6B7280': 'u-text-secondary',
    'u-c-h9CA3AF': 'u-text-tertiary',
    'u-bg-h2563EB': 'u-bg-brand',
}

ALIASES = {
    'u-justify-around': 'justify-content: space-around;',
    'u-overflow-hidden': 'overflow: hidden;',
    'u-ellipsis-text': 'text-overflow: ellipsis;',
    'u-nowrap': 'white-space: nowrap;',
    'u-text-secondary': 'color: var(--mfp-color-text-secondary);',
    'u-text-tertiary': 'color: var(--mfp-color-text-tertiary);',
    'u-bg-brand': 'background: var(--mfp-color-primary);',
    'u-text-17px': 'font-size: 17px;',
    'u-text-22px': 'font-size: 22px;',
    'u-text-32px': 'font-size: 32px;',
}

count = 0
for f in sorted(list((ROOT / 'views').rglob('*.vue')) + list((ROOT / 'layouts').glob('*.vue'))):
    src = f.read_text(encoding='utf-8')
    orig = src
    for old, new in RENAME.items():
        src = src.replace(old, new)
    if src != orig:
        f.write_text(src, encoding='utf-8')
        count += 1

extra = ROOT / 'styles' / 'utilities.extra.css'
src = extra.read_text(encoding='utf-8')
src += '\n/* 语义化别名（normalize_classes.py 生成）*/\n'
for cls, decl in sorted(ALIASES.items()):
    src += f'.{cls} {{ {decl} }}\n'
extra.write_text(src, encoding='utf-8')
print(f'normalized files: {count}, aliases: {len(ALIASES)}')
