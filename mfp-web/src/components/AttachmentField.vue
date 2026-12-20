<template>
  <div class="attach-field" :class="{ 'attach-field--readonly': readonly }">
    <!-- 上传区（编辑态） -->
    <div v-if="!readonly" class="attach-toolbar">
      <el-button size="small" :loading="uploading" :disabled="atLimit" @click="pickFiles">
        <AppIcon name="Paperclip" class="u-mr-1" />{{ uploading ? '上传中…' : '选择文件' }}
      </el-button>
      <span class="attach-hint">{{ hintText }}</span>
      <input ref="inputRef" type="file" class="attach-input" :accept="acceptAttr" :multiple="maxCount > 1" @change="onFileChange" />
    </div>

    <!-- 已上传文件列表 -->
    <ul v-if="rows.length" class="attach-list">
      <li v-for="row in rows" :key="row.id" class="attach-item">
        <AppIcon name="Document" class="attach-item-icon" />
        <span class="attach-item-name" :title="row.name">{{ row.name }}</span>
        <span class="attach-item-size">{{ row.sizeText }}</span>
        <el-button v-if="row.uploaded" text size="small" class="attach-item-op" title="下载" @click="download(row)">
          <AppIcon name="Download" />
        </el-button>
        <el-button v-if="!readonly" text size="small" class="attach-item-op attach-item-del" title="删除" @click="remove(row)">
          <AppIcon name="Close" />
        </el-button>
      </li>
    </ul>
    <div v-else-if="readonly" class="attach-empty">—</div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import AppIcon from './AppIcon.vue'
import { fileDelete, fileDownloadUrl, fileMeta, fileUploadChunk, fileUploadInit, fileUploadMerge } from '../api'
import type { FormField } from '../utils/formSchema'

const props = withDefaults(defineProps<{
  field: FormField
  modelValue: any
  readonly?: boolean
}>(), { readonly: false })

const emit = defineEmits<{ (e: 'update:modelValue', value: number[]): void }>()

/** 分片大小 2MB；后端单请求上限 50MB，留足余量 */
const CHUNK_SIZE = 2 * 1024 * 1024
/** 并行上传分片数 */
const CONCURRENCY = 3

const inputRef = ref<HTMLInputElement | null>(null)
const uploading = ref(false)

interface Row {
  id: number
  name: string
  sizeText: string
  uploaded: boolean
}

const rows = ref<Row[]>([])

const maxCount = computed(() => Math.max(1, Number(props.field.maxCount) || 5))
const maxSizeMb = computed(() => Math.max(1, Number(props.field.maxSizeMb) || 20))
const acceptTypes = computed<string[]>(() => {
  const raw = props.field.acceptTypes
  if (!Array.isArray(raw)) return []
  return raw.map(t => String(t).trim().toLowerCase()).filter(Boolean)
})
const acceptAttr = computed(() => acceptTypes.value.join(','))
const atLimit = computed(() => rows.value.length >= maxCount.value)

const hintText = computed(() => {
  const parts = [`最多 ${maxCount.value} 个`, `单文件 ≤ ${maxSizeMb.value}MB`]
  if (acceptTypes.value.length) parts.push(`支持 ${acceptTypes.value.join(' / ')}`)
  return parts.join(' · ')
})

/** 当前值归一化为 id 数组（历史值可能是字符串或逗号分隔） */
function toIdArray(v: unknown): number[] {
  if (Array.isArray(v)) return v.map(x => Number(x)).filter(n => Number.isFinite(n) && n > 0)
  if (v === null || v === undefined || v === '') return []
  const n = Number(v)
  return Number.isFinite(n) && n > 0 ? [n] : []
}

function emitValue(ids: number[]): void {
  emit('update:modelValue', ids)
}

function formatSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

/** 同步外部值 → 行列表（只增删差集，避免重复拉取元信息） */
async function syncFromValue(): Promise<void> {
  const ids = toIdArray(props.modelValue)
  const keep = new Set(ids)
  rows.value = rows.value.filter(r => keep.has(r.id))
  const known = new Set(rows.value.map(r => r.id))
  const missing = ids.filter(id => !known.has(id))
  if (!missing.length) return
  const fetched = await Promise.all(missing.map(async id => {
    try {
      const meta: any = await fileMeta(id)
      return { id, name: meta?.fileName || `文件 ${id}`, sizeText: formatSize(Number(meta?.fileSize) || 0), uploaded: true }
    } catch {
      return { id, name: `文件 ${id}`, sizeText: '', uploaded: true }
    }
  }))
  // 按 ids 顺序排列，保证展示顺序与值一致
  const map = new Map<number, Row>()
  for (const r of [...rows.value, ...fetched]) map.set(r.id, r)
  rows.value = ids.map(id => map.get(id)).filter((r): r is Row => !!r)
}

function pickFiles(): void {
  if (atLimit.value) {
    ElMessage.warning(`最多上传 ${maxCount.value} 个文件`)
    return
  }
  inputRef.value?.click()
}

function validateFile(file: File): string | null {
  if (file.size > maxSizeMb.value * 1024 * 1024) {
    return `文件「${file.name}」超过 ${maxSizeMb.value}MB 限制`
  }
  if (acceptTypes.value.length) {
    const lower = file.name.toLowerCase()
    const ok = acceptTypes.value.some(t => {
      const ext = t.startsWith('.') ? t : `.${t}`
      return lower.endsWith(ext)
    })
    if (!ok) return `文件「${file.name}」类型不支持（允许：${acceptTypes.value.join(' / ')}）`
  }
  return null
}

/** 分片上传单个文件，返回 fileId；失败抛错 */
async function uploadOne(file: File): Promise<number> {
  const chunkTotal = Math.max(1, Math.ceil(file.size / CHUNK_SIZE))
  const init: any = await fileUploadInit({
    fileName: file.name,
    fileSize: file.size,
    chunkTotal,
    chunkSize: CHUNK_SIZE
  })
  const uploadId = String(init?.uploadId ?? init?.fileId ?? '')
  if (!uploadId) throw new Error('上传初始化失败')

  // 简单并发池：同时最多 CONCURRENCY 个分片
  let cursor = 0
  const worker = async (): Promise<void> => {
    while (cursor < chunkTotal) {
      const index = cursor++
      const start = index * CHUNK_SIZE
      const blob = file.slice(start, Math.min(file.size, start + CHUNK_SIZE))
      const fd = new FormData()
      fd.append('file', blob, `${file.name}.part${index}`)
      fd.append('uploadId', uploadId)
      fd.append('chunkIndex', String(index))
      await fileUploadChunk(fd)
    }
  }
  await Promise.all(Array.from({ length: Math.min(CONCURRENCY, chunkTotal) }, () => worker()))

  const merged: any = await fileUploadMerge(uploadId)
  const fileId = Number(merged?.fileId ?? init?.fileId)
  if (!Number.isFinite(fileId) || fileId <= 0) throw new Error('上传合并失败')
  return fileId
}

async function onFileChange(ev: Event): Promise<void> {
  const input = ev.target as HTMLInputElement
  const files = Array.from(input.files || [])
  input.value = ''
  if (!files.length) return

  const remaining = maxCount.value - rows.value.length
  const accepted: File[] = []
  for (const f of files) {
    const err = validateFile(f)
    if (err) {
      ElMessage.warning(err)
      continue
    }
    if (accepted.length >= remaining) {
      ElMessage.warning(`最多上传 ${maxCount.value} 个文件，已忽略多余文件`)
      break
    }
    accepted.push(f)
  }
  if (!accepted.length) return

  uploading.value = true
  const ids = toIdArray(props.modelValue)
  try {
    for (const file of accepted) {
      try {
        const id = await uploadOne(file)
        ids.push(id)
        rows.value = [...rows.value, { id, name: file.name, sizeText: formatSize(file.size), uploaded: true }]
        emitValue([...ids])
      } catch (e: any) {
        ElMessage.error(`「${file.name}」上传失败：${e?.message || '请重试'}`)
      }
    }
  } finally {
    uploading.value = false
  }
}

async function remove(row: Row): Promise<void> {
  const ids = toIdArray(props.modelValue).filter(id => id !== row.id)
  rows.value = rows.value.filter(r => r.id !== row.id)
  emitValue(ids)
  // 尽力删除物理文件；已关联流程附件时后端可能拒绝，忽略即可
  try {
    await fileDelete(row.id)
  } catch { /* 忽略 */ }
}

function download(row: Row): void {
  const token = localStorage.getItem('mfp_token') || ''
  // 下载接口需要登录态，用 fetch 带 Authorization 头取 blob 再触发浏览器下载
  fetch(fileDownloadUrl(row.id), { headers: token ? { Authorization: token } : {} })
    .then(resp => {
      if (!resp.ok) throw new Error('下载失败')
      return resp.blob()
    })
    .then(blob => {
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = row.name
      document.body.appendChild(a)
      a.click()
      a.remove()
      URL.revokeObjectURL(url)
    })
    .catch(() => ElMessage.error('文件下载失败'))
}

watch(() => props.modelValue, () => { void syncFromValue() }, { deep: true })
onMounted(() => { void syncFromValue() })

defineExpose({ uploading })
</script>

<style scoped>
.attach-field { width: 100%; }
.attach-toolbar { display: flex; align-items: center; gap: var(--mfp-space-2); flex-wrap: wrap; }
.attach-hint { font-size: var(--mfp-font-size-xs); color: var(--mfp-color-text-tertiary); }
.attach-input { display: none; }
.attach-list { list-style: none; margin: var(--mfp-space-2) 0 0; padding: 0; display: flex; flex-direction: column; gap: var(--mfp-space-1); }
.attach-item {
  display: flex;
  align-items: center;
  gap: var(--mfp-space-2);
  padding: 4px 8px;
  border: 1px solid var(--mfp-color-border);
  border-radius: var(--mfp-radius-sm);
  background: var(--mfp-color-bg-muted);
  font-size: var(--mfp-font-size-sm);
}
.attach-item-icon { color: var(--mfp-color-text-tertiary); }
.attach-item-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--mfp-color-text-primary); }
.attach-item-size { color: var(--mfp-color-text-tertiary); font-size: var(--mfp-font-size-xs); flex-shrink: 0; }
.attach-item-op { padding: 2px 4px; }
.attach-item-del { color: var(--mfp-color-danger); }
.attach-empty { color: var(--mfp-color-text-tertiary); font-size: var(--mfp-font-size-sm); }
</style>
