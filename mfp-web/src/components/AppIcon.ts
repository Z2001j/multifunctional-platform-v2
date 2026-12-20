/**
 * 图标注册表与语义映射
 *
 * 设计约束：
 * 1. 显式 import 实际用到的图标（不用 import * as），避免打包体积膨胀；
 * 2. 图标名全部来自 @element-plus/icons-vue（编译期校验，写错即构建失败）；
 * 3. 本文件只存数据，不含任何颜色值（颜色交给 currentColor）。
 */
import {
  ArrowDown, ArrowLeft, ArrowRight, ArrowUp, Back, Bell, Check, CircleCheck,
  CircleClose, Clock, Close, Connection, Document, Download, EditPen, Finished,
  FolderOpened, Grid, HomeFilled, Link, Loading, Lock, Notebook, OfficeBuilding,
  Operation, Paperclip, Moon, Plus, Position, Promotion, Refresh, RefreshRight,
  Remove, Search, Setting, Sunny, Tickets, Timer, User, VideoPause, WarnTriangleFilled,
} from '@element-plus/icons-vue'
import type { Component } from 'vue'

/** 图标组件注册表 */
export const ICON_REGISTRY: Record<string, Component> = {
  ArrowDown, ArrowLeft, ArrowRight, ArrowUp, Back, Bell, Check, CircleCheck,
  CircleClose, Clock, Close, Connection, Document, Download, EditPen, Finished,
  FolderOpened, Grid, HomeFilled, Link, Loading, Lock, Notebook, OfficeBuilding,
  Operation, Paperclip, Moon, Plus, Position, Promotion, Refresh, RefreshRight,
  Remove, Search, Setting, Sunny, Tickets, Timer, User, VideoPause, WarnTriangleFilled,
}

/** 菜单 code → 图标名（后端返回 code 优先） */
export const MENU_ICONS: Record<string, string> = {
  'menu:dashboard': 'HomeFilled',
  'menu:todo': 'Tickets',
  'menu:org': 'User',
  'menu:department': 'OfficeBuilding',
  'menu:wf': 'Promotion',
  'menu:sys': 'Setting',
  'menu:me': 'User',
}

/** 菜单中文名 → 图标名（code 缺失时兜底） */
export const MENU_NAME_ICONS: Record<string, string> = {
  '工作台': 'HomeFilled', '待办中心': 'Tickets', '人员管理': 'User',
  '部门管理': 'OfficeBuilding', '流程管理': 'Promotion', '系统管理': 'Setting',
  '个人中心': 'User', '消息中心': 'Bell',
}

export const MENU_FALLBACK_ICON = 'Document'

/** 交互态语义图标 */
export const SEMANTIC_ICONS = {
  empty: 'FolderOpened',
  searchEmpty: 'Search',
  serverError: 'WarnTriangleFilled',
  businessError: 'CircleClose',
  networkError: 'Link',
  authError: 'Lock',
  loading: 'Loading',
  retry: 'Refresh',
} as const
