<template>
  <div class="auth-page">
    <div class="auth-shell">
      <aside class="auth-visual">
        <div class="auth-brand"><LogoMark :size="36" />Fitness Agent</div>
        <div class="visual-main">
          <h1>记录每一次训练<br />让 AI 教练陪你变强</h1>
          <p>训练记录 · 训练计划 · 饮食营养 · 数据复盘，一个账号全部搞定。</p>
          <ul class="auth-features">
            <li><i><Check :size="12" :stroke-width="3" /></i>1324 个中文动作库，按肌群与器械两级分类</li>
            <li><i><Check :size="12" :stroke-width="3" /></i>多 Agent AI 教练：计划 / 分析 / 营养 / 训练</li>
            <li><i><Check :size="12" :stroke-width="3" /></i>长期记忆 + 知识库检索，越用越懂你</li>
          </ul>
        </div>
        <div class="visual-foot">© 2026 Fitness Agent · 为认真训练的人而做</div>
      </aside>

      <section class="auth-form">
        <div class="form-head">
          <h2>{{ title }}</h2>
          <p>{{ subtitle }}</p>
        </div>
        <slot />
      </section>
    </div>
  </div>
</template>

<script setup>
import { Check } from 'lucide-vue-next'
import LogoMark from './LogoMark.vue'

defineProps({
  title: { type: String, default: '欢迎回来' },
  subtitle: { type: String, default: '登录你的账号，继续今天的训练' },
})
</script>
