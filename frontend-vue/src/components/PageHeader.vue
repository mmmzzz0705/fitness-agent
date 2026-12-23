<template>
  <div class="page-head">
    <div class="page-head-left">
      <div v-if="icon" class="page-icon" :class="tone ? 'tone-' + tone : ''">
        <component :is="icon" :size="21" :stroke-width="2.1" />
      </div>
      <div style="min-width: 0">
        <h2 class="page-title">{{ title }}</h2>
        <div v-if="subtitle" class="page-sub">{{ subtitle }}</div>
      </div>
    </div>
    <div class="page-actions"><slot /></div>
  </div>
</template>

<script setup>
defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  icon: { type: [Object, Function], default: null },
  tone: { type: String, default: '' },
})
</script>
