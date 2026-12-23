<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 64 64"
    fill="none"
    xmlns="http://www.w3.org/2000/svg"
    aria-hidden="true"
    class="logo-mark-svg"
  >
    <defs>
      <linearGradient :id="bgId" x1="8" y1="4" x2="56" y2="60" gradientUnits="userSpaceOnUse">
        <stop stop-color="#FFA266" />
        <stop offset=".52" stop-color="#FF6426" />
        <stop offset="1" stop-color="#E23A00" />
      </linearGradient>
      <radialGradient :id="glowId" cx="0" cy="0" r="1" gradientUnits="userSpaceOnUse" gradientTransform="translate(47 8) rotate(128) scale(44)">
        <stop stop-color="#fff" stop-opacity=".42" />
        <stop offset="1" stop-color="#fff" stop-opacity="0" />
      </radialGradient>
      <linearGradient :id="fId" x1="16" y1="14" x2="40" y2="50" gradientUnits="userSpaceOnUse">
        <stop stop-color="#fff" />
        <stop offset="1" stop-color="#FFE9DE" />
      </linearGradient>
    </defs>
    <rect x="2" y="2" width="60" height="60" rx="18" :fill="`url(#${bgId})`" />
    <rect x="2" y="2" width="60" height="60" rx="18" :fill="`url(#${glowId})`" />
    <rect x="2.75" y="2.75" width="58.5" height="58.5" rx="17.25" stroke="#fff" stroke-opacity=".24" stroke-width="1.5" />
    <!-- F 字母：训练/力量 -->
    <rect x="16" y="15" width="8" height="34" rx="4" :fill="`url(#${fId})`" />
    <rect x="16" y="15" width="24" height="8" rx="4" :fill="`url(#${fId})`" />
    <rect x="16" y="28" width="19" height="8" rx="4" :fill="`url(#${fId})`" />
    <!-- AI 星芒 -->
    <path d="M47 8.2c.75 4.6 2.7 6.55 7.3 7.3-4.6.75-6.55 2.7-7.3 7.3-.75-4.6-2.7-6.55-7.3-7.3 4.6-.75 6.55-2.7 7.3-7.3Z" fill="#fff" />
    <circle cx="54.6" cy="26.4" r="2.1" fill="#fff" fill-opacity=".9" />
  </svg>
</template>

<script setup>
import { useId } from 'vue'

defineProps({
  size: { type: [Number, String], default: 36 },
})

// 每个实例使用唯一渐变 id，避免侧边栏/移动端两处实例重复 id 导致渐变失效
const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '')
const bgId = `fa-bg-${uid}`
const glowId = `fa-glow-${uid}`
const fId = `fa-f-${uid}`
</script>
