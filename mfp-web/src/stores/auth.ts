import { defineStore } from 'pinia'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('mfp_token') || '',
    needChangePwd: localStorage.getItem('mfp_need_change') === '1',
    me: null as any,
    unread: 0
  }),
  getters: {
    perms(): string[] { return this.me?.perms || [] },
    roles(): string[] { return this.me?.roles || [] },
    menus(): any[] { return this.me?.menus || [] },
    hasPerm: (s) => (code: string) => (s.me?.perms || []).includes(code) || (s.me?.roles || []).includes('SYS_ADMIN')
  },
  actions: {
    setToken(token: string, needChange: boolean) {
      this.token = token
      this.needChangePwd = needChange
      localStorage.setItem('mfp_token', token)
      localStorage.setItem('mfp_need_change', needChange ? '1' : '0')
    },
    async loadMe() {
      const { me } = await import('../api')
      this.me = await me()
      this.needChangePwd = !!this.me?.needChangePwd
    },
    clear() {
      this.token = ''
      this.me = null
      localStorage.removeItem('mfp_token')
      localStorage.removeItem('mfp_need_change')
    }
  }
})
