<template>
  <div class="coach-layout">
    <!-- 会话列表（桌面） -->
    <aside class="conv-panel hide-mobile">
      <button class="btn block" :disabled="streaming" @click="newConversation"><Plus :size="15" :stroke-width="2.4" />新会话</button>
      <div class="conv-list">
        <div v-if="!conversations.length" class="muted" style="padding: 8px 4px">还没有会话</div>
        <div
          v-for="c in conversations"
          :key="c.id"
          class="conv-item"
          :class="{ on: c.id === currentId }"
          @click="selectConversation(c.id)"
        >
          <span class="conv-title">{{ c.title || '新会话' }}</span>
          <span class="conv-actions">
            <span class="conv-btn" title="重命名" @click.stop="rename(c)">✎</span>
            <span class="conv-btn" title="删除" @click.stop="removeConversation(c.id)">×</span>
          </span>
        </div>
      </div>
    </aside>

    <!-- 对话区 -->
    <section class="chat-panel">
      <div class="chat-head">
        <div class="row" style="gap: 10px">
          <b style="font-size: 16px; display: inline-flex; align-items: center; gap: 8px">
            <span class="coach-mark"><Sparkles :size="17" :stroke-width="2.2" /></span> AI 教练
          </b>
          <select v-if="conversations.length" class="input sm only-mobile" style="max-width: 150px" :value="currentId" @change="selectConversation(Number($event.target.value))">
            <option :value="null" disabled>选择会话</option>
            <option v-for="c in conversations" :key="c.id" :value="c.id">{{ c.title || '新会话' }}</option>
          </select>
        </div>
        <div class="row" style="gap: 8px">
          <span class="muted hide-mobile">可以查训练记录、生成计划、记饮食</span>
          <button class="btn sm ghost" @click="openMemories"><Brain :size="14" />记忆</button>
          <button class="btn sm ghost only-mobile" :disabled="streaming" @click="newConversation"><Plus :size="14" />新会话</button>
        </div>
      </div>

      <div ref="msgEl" class="msgs">
        <div v-if="!messages.length && !streaming" class="welcome">
          <div class="welcome-orb"><Sparkles :size="30" :stroke-width="1.9" /></div>
          <b style="font-size: 18px">今天想聊点什么？</b>
          <div class="muted" style="margin: 6px 0 18px">我会读取你的训练和饮食数据再回答，不会瞎编</div>
          <div class="quick">
            <button v-for="q in QUICK" :key="q.text" class="quick-item" @click="send(q.text)">
              <span class="quick-ic"><component :is="q.icon" :size="16" :stroke-width="2" /></span>
              <span>{{ q.text }}</span>
              <ChevronRight :size="15" class="quick-arrow" />
            </button>
          </div>
        </div>

        <template v-for="(m, i) in messages" :key="i">
          <div v-if="m.role === 'ASSISTANT' && m.tool_calls?.length" class="tool-list">
            <div v-for="(t, ti) in m.tool_calls" :key="ti" class="tool-card done">
              <i><Check :size="11" :stroke-width="3" /></i>{{ toolLabel(t.name) }} <em>{{ toolDetail(t) }}</em>
            </div>
          </div>
          <div class="msg" :class="m.role === 'USER' ? 'me' : 'ai'">
            <div v-if="m.role === 'ASSISTANT' && m.agent_name" class="agent-tag">✦ {{ agentLabel(m.agent_name) }}</div>
            <MarkdownBody v-if="m.role === 'ASSISTANT'" :source="m.content" />
            <template v-else>{{ m.content }}</template>
          </div>
          <div v-if="m.role === 'ASSISTANT' && m.artifacts?.length" class="artifact-row">
            <div v-for="(a, ai) in m.artifacts" :key="ai" class="artifact-card">
              <template v-if="a.type === 'plan'">
                <span>📋 {{ a.action === 'updated' ? '计划已更新' : '计划已保存' }}：{{ a.name || '训练计划' }}</span>
                <router-link to="/plans" class="btn sm">查看 / 激活</router-link>
              </template>
              <template v-else-if="a.type === 'diet_logged'">
                <span>🍽 已记录饮食：{{ a.foodName }}（{{ a.calories }} kcal）</span>
                <router-link to="/diet" class="btn sm ghost">查看饮食</router-link>
              </template>
              <template v-else-if="a.type === 'workout_logged'">
                <span>💪 已记录训练：{{ a.name }}（容量 {{ a.totalVolume ?? '-' }} kg）</span>
                <router-link :to="`/workouts/${a.id}`" class="btn sm ghost">查看训练</router-link>
              </template>
            </div>
          </div>
          <div v-else-if="m.role === 'ASSISTANT' && !m.artifacts?.length && hasPlanTool(m)" class="artifact-row">
            <router-link to="/plans" class="btn sm ghost">去「计划」页查看</router-link>
          </div>
        </template>

        <!-- 流式中的助手消息 -->
        <template v-if="streaming">
          <div v-if="liveTools.length" class="tool-list">
            <div v-for="(t, ti) in liveTools" :key="ti" class="tool-card" :class="{ done: t.done }">
              <i><Check v-if="t.done" :size="11" :stroke-width="3" /><Loader2 v-else :size="11" class="spin" /></i>{{ toolLabel(t.name) }} <em>{{ toolDetail(t) }}</em>
            </div>
          </div>
          <div v-if="liveText" class="msg ai">
            <div v-if="liveAgent" class="agent-tag">✦ {{ agentLabel(liveAgent) }}</div>
            <MarkdownBody :source="liveText" /><span class="caret"></span>
          </div>
          <div v-else-if="!liveTools.length" class="msg ai thinking">
            <span v-if="liveAgent" class="agent-tag">✦ {{ agentLabel(liveAgent) }}</span>
            思考中<span class="caret"></span>
          </div>
        </template>

        <div v-if="error" class="error-box"><AlertTriangle :size="15" />{{ error }}</div>
      </div>

      <div class="input-bar">
        <textarea
          v-model="input"
          rows="1"
          placeholder="和教练说点什么…（Enter 发送，Shift+Enter 换行）"
          @keydown.enter.exact.prevent="onEnter"
          @input="autoGrow"
        ></textarea>
        <button v-if="streaming" class="btn ghost" style="height: 44px" @click="stopStreaming"><Square :size="13" fill="currentColor" />停止</button>
        <button v-else class="btn" style="height: 44px" :disabled="!input.trim()" @click="onEnter"><Send :size="15" />发送</button>
      </div>
    </section>

    <!-- 记忆抽屉 -->
    <div v-if="showMemories" class="modal-mask" @click.self="showMemories = false">
      <div class="modal" style="width: 640px">
        <div class="row between" style="margin-bottom: 12px">
          <b style="font-size: 16px">AI 记住的信息</b>
          <button class="btn sm ghost" @click="showMemories = false">关闭</button>
        </div>
        <div class="muted" style="margin-bottom: 10px">结构化画像（在「指标 → 训练画像」可编辑）</div>
        <div class="memory-box">
          <div v-for="line in profileLines" :key="line" style="font-size: 13px">· {{ line }}</div>
          <div v-if="!profileLines.length" class="muted">暂无画像信息</div>
        </div>

        <div class="row between" style="margin: 14px 0 6px">
          <div class="muted">事实记忆（{{ memories.facts.length }}）</div>
          <button class="btn sm danger" :disabled="!memories.facts.length && !memories.semantic.length" @click="clearAllMemories">清空全部记忆</button>
        </div>
        <div v-if="!memories.facts.length" class="muted" style="font-size: 13px">暂无</div>
        <div v-for="f in memories.facts" :key="'f' + f.id" class="mem-row">
          <span class="tag gray">{{ f.memory_type }}</span>
          <span class="mem-text">{{ f.content }}</span>
          <span class="conv-btn" title="删除" @click="removeFact(f.id)">×</span>
        </div>

        <div class="muted" style="margin: 14px 0 6px">语义记忆摘要（{{ memories.semantic.length }}）</div>
        <div v-if="!memories.semantic.length" class="muted" style="font-size: 13px">暂无</div>
        <div v-for="s in memories.semantic" :key="'s' + s.id" class="mem-row">
          <span class="tag b">摘要</span>
          <span class="mem-text">{{ s.content }}</span>
          <span class="conv-btn" title="删除" @click="removeSemantic(s.id)">×</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, nextTick } from 'vue'
import {
  listConversations, getMessages, deleteConversation, renameConversation,
  getMemories, deleteFact, deleteSemantic, clearMemories, streamChat,
} from '../api/agent'
import { getProfile } from '../api/profile'
import { toast } from '../utils/toast'
import MarkdownBody from '../components/MarkdownBody.vue'
import {
  Sparkles, Plus, Brain, Send, Square, Check, Loader2, AlertTriangle, ChevronRight,
  BarChart3, ClipboardList, Flame, HeartPulse,
} from 'lucide-vue-next'

const QUICK = [
  { text: '帮我分析一下我最近 30 天的训练情况', icon: BarChart3 },
  { text: '帮我生成一份 4 周增肌训练计划', icon: ClipboardList },
  { text: '今天还能吃多少？', icon: Flame },
  { text: '深蹲膝盖疼有什么替代动作？', icon: HeartPulse },
]
const AGENT_LABELS = { plan: '计划教练', analyst: '分析教练', nutrition: '营养教练', coach: '训练教练', chat: '助手' }
const agentLabel = (k) => AGENT_LABELS[k] || k
const TOOL_LABELS = {
  get_workout_history: '查询训练记录',
  get_workout_detail: '查看训练详情',
  get_stats_overview: '查询统计概览',
  get_stats_pr: '查询个人最佳',
  get_muscle_distribution: '查询肌群分布',
  search_exercises: '搜索动作库',
  get_exercises_for_plan: '获取候选动作',
  list_plans: '查看我的计划',
  get_plan: '查看计划详情',
  create_training_plan: '创建训练计划',
  update_training_plan: '更新训练计划',
  activate_training_plan: '激活训练计划',
  get_diet_summary: '查询饮食汇总',
  search_knowledge: '检索知识库',
  log_diet: '记录饮食',
  log_workout: '记录训练',
  get_body_metrics: '查询体重趋势',
}
const toolLabel = (name) => TOOL_LABELS[name] || name
const toolDetail = (t) => {
  const a = t?.args || t?.input || {}
  if (!a || typeof a !== 'object') return t?.name || ''
  const pick = a.keyword || a.body_part || a.body_parts || a.name || a.food_name || a.query || a.range || a.days
  if (pick) return String(pick).slice(0, 18)
  if (a.plan_id) return `#${a.plan_id}`
  if (a.workout_id) return `#${a.workout_id}`
  if (a.date_str) return a.date_str
  return ''
}
const hasPlanTool = (m) => (m.tool_calls || []).some((t) => ['create_training_plan', 'update_training_plan', 'activate_training_plan'].includes(t.name))

const conversations = ref([])
const currentId = ref(null)
const messages = ref([])
const input = ref('')
const streaming = ref(false)
const liveText = ref('')
const liveTools = ref([])
const liveAgent = ref('')
const error = ref('')
const msgEl = ref(null)

// 记忆抽屉
const showMemories = ref(false)
const memories = ref({ facts: [], semantic: [] })
const profile = ref({})
const profileLines = computed(() => {
  const p = profile.value || {}
  const level = { BEGINNER: '新手', INTERMEDIATE: '中级', ADVANCED: '高级' }[p.experienceLevel] || p.experienceLevel
  const rows = [
    ['目标', p.goal], ['水平', level], ['每周次数', p.weeklyFrequency], ['身高', p.heightCm && p.heightCm + ' cm'],
    ['体重', p.weightKg && p.weightKg + ' kg'], ['器械', p.equipment], ['伤病', p.injuries], ['偏好', p.preferences],
    ['饮食目标', p.dailyCalories && `${p.dailyCalories} kcal / 蛋白 ${p.proteinG || '-'}g`],
  ]
  return rows.filter(([, v]) => v).map(([k, v]) => `${k}：${v}`)
})

let controller = null

async function scrollBottom() {
  await nextTick()
  if (msgEl.value) msgEl.value.scrollTop = msgEl.value.scrollHeight
}

async function loadConversations() {
  conversations.value = await listConversations()
}

async function selectConversation(id) {
  if (streaming.value || !id) return
  currentId.value = id
  error.value = ''
  messages.value = await getMessages(id)
  await scrollBottom()
}

function newConversation() {
  if (streaming.value) return
  currentId.value = null
  messages.value = []
  error.value = ''
}

async function rename(c) {
  if (streaming.value) return
  const title = prompt('会话名称', c.title || '')
  if (title == null) return
  const t = title.trim()
  if (!t) return
  await renameConversation(c.id, t)
  await loadConversations()
  toast('已重命名', 'success')
}

async function removeConversation(id) {
  if (streaming.value) return
  if (!confirm('删除该会话？')) return
  await deleteConversation(id)
  if (currentId.value === id) newConversation()
  await loadConversations()
}

function autoGrow(e) {
  const el = e.target
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 120) + 'px'
}

async function onEnter() {
  const text = input.value.trim()
  if (!text || streaming.value) return
  input.value = ''
  await send(text)
}

function stopStreaming() {
  controller?.abort()
}

async function send(text) {
  if (streaming.value) return
  error.value = ''
  messages.value.push({ role: 'USER', content: text })
  liveText.value = ''
  liveTools.value = []
  liveAgent.value = ''
  streaming.value = true
  controller = new AbortController()
  let pushed = false
  await scrollBottom()

  try {
    await streamChat({
      conversationId: currentId.value,
      message: text,
      signal: controller.signal,
      onEvent: (event, data) => {
        if (event === 'agent') {
          liveAgent.value = data.agent || ''
          scrollBottom()
        } else if (event === 'reset') {
          liveText.value = ''
          liveTools.value = []
        } else if (event === 'discard') {
          // 模型在调用工具前的过渡语被丢弃，清掉当前已展示文本
          liveText.value = ''
        } else if (event === 'token') {
          liveText.value += data.content || ''
          scrollBottom()
        } else if (event === 'tool_call') {
          liveTools.value.push({ name: data.name, args: data.args || {}, done: false })
          scrollBottom()
        } else if (event === 'tool_result') {
          const t = liveTools.value.find((x) => x.name === data.name && !x.done)
          if (t) t.done = true
          scrollBottom()
        } else if (event === 'done') {
          currentId.value = data.conversationId
          messages.value.push({
            role: 'ASSISTANT',
            content: liveText.value || '（没有返回内容）',
            agent_name: data.agent || liveAgent.value || '',
            tool_calls: liveTools.value.map((t) => ({ name: t.name, input: t.args })),
            artifacts: data.artifacts || [],
          })
          pushed = true
          liveText.value = ''
          liveTools.value = []
          liveAgent.value = ''
        } else if (event === 'error') {
          error.value = data.message || '出错了'
          if (liveText.value) {
            messages.value.push({ role: 'ASSISTANT', content: liveText.value, agent_name: liveAgent.value })
            liveText.value = ''
            pushed = true
          }
        }
      },
    })
  } catch (e) {
    if (e.name === 'AbortError') {
      if (liveText.value) {
        messages.value.push({ role: 'ASSISTANT', content: liveText.value + '\n\n（已停止生成）', agent_name: liveAgent.value })
        pushed = true
      }
      toast('已停止生成')
    } else {
      error.value = e.message || '网络错误'
    }
  } finally {
    streaming.value = false
    controller = null
    if (!pushed && liveText.value) {
      messages.value.push({ role: 'ASSISTANT', content: liveText.value, agent_name: liveAgent.value })
    }
    liveText.value = ''
    liveTools.value = []
    liveAgent.value = ''
    loadConversations()
    scrollBottom()
  }
}

async function openMemories() {
  showMemories.value = true
  await loadMemories()
}

async function loadMemories() {
  const [m, p] = await Promise.all([getMemories(), getProfile().catch(() => ({}))])
  memories.value = { facts: m.facts || [], semantic: m.semantic || [] }
  profile.value = p || {}
}

async function removeFact(id) {
  await deleteFact(id)
  await loadMemories()
}

async function removeSemantic(id) {
  await deleteSemantic(id)
  await loadMemories()
}

async function clearAllMemories() {
  if (!confirm('确定清空 AI 记住的全部记忆（事实 + 语义摘要）？画像不受影响。')) return
  await clearMemories()
  await loadMemories()
  toast('记忆已清空', 'success')
}

onMounted(loadConversations)
</script>

<style scoped>
.coach-layout {
  display: flex;
  gap: 16px;
  height: calc(100vh - 150px);
  min-height: 520px;
}
.conv-panel {
  width: 240px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.conv-list { flex: 1; overflow-y: auto; display: flex; flex-direction: column; gap: 2px; }
.conv-item {
  padding: 10px 12px;
  border-radius: 10px;
  cursor: pointer;
  font-size: 13px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  color: var(--ink-2);
}
.conv-item:hover { background: var(--surface-2); }
.conv-item.on { background: var(--primary-soft); color: var(--primary); font-weight: 600; }
.conv-title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; flex: 1; min-width: 0; }
.conv-actions { display: flex; gap: 2px; flex-shrink: 0; }
.conv-btn { color: var(--ink-3); font-size: 14px; padding: 0 3px; cursor: pointer; }
.conv-btn:hover { color: var(--danger); }
.conv-item .conv-btn:first-child:hover { color: var(--primary); }

.chat-panel {
  flex: 1;
  min-width: 0;
  background: var(--surface);
  border: 1px solid rgba(16, 24, 40, .055);
  border-radius: var(--radius-l);
  box-shadow: var(--shadow-card);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.chat-head {
  padding: 14px 18px;
  border-bottom: 1px solid var(--line);
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.msgs {
  flex: 1;
  overflow-y: auto;
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  background: var(--bg);
}
.coach-mark {
  width: 30px;
  height: 30px;
  border-radius: 10px;
  display: grid;
  place-items: center;
  color: #fff;
  background: linear-gradient(140deg, var(--primary-2), var(--primary) 70%);
  box-shadow: 0 8px 18px -8px var(--primary-glow);
}
.welcome { text-align: center; margin: auto 0; padding: 20px; }
.welcome-orb {
  width: 64px;
  height: 64px;
  margin: 0 auto 14px;
  border-radius: 22px;
  display: grid;
  place-items: center;
  color: #fff;
  background:
    radial-gradient(40px 30px at 75% 20%, rgba(255, 255, 255, .35), transparent 70%),
    linear-gradient(140deg, #FF8A4C, #FF4D1C 72%);
  box-shadow: 0 18px 34px -12px rgba(255, 90, 31, .65), inset 0 1px 0 rgba(255, 255, 255, .3);
}
.quick { display: flex; flex-direction: column; gap: 9px; max-width: 420px; margin: 0 auto; }
.quick-item {
  display: flex;
  align-items: center;
  gap: 10px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 14px;
  padding: 11px 13px;
  font-size: 13px;
  color: var(--ink-2);
  cursor: pointer;
  text-align: left;
  box-shadow: 0 4px 14px -10px rgba(16, 24, 40, .18);
  transition: all .16s;
}
.quick-item:hover { border-color: #FFB593; color: var(--primary); transform: translateY(-1px); box-shadow: 0 10px 22px -14px rgba(255, 90, 31, .55); }
.quick-ic {
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  background: var(--primary-soft);
  color: var(--primary);
  flex-shrink: 0;
}
.quick-arrow { margin-left: auto; opacity: .45; }
.quick-item:hover .quick-arrow { opacity: 1; }
.spin { animation: spin .9s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
.msg {
  max-width: 84%;
  padding: 12px 14px;
  border-radius: 14px;
  font-size: 14px;
  line-height: 1.7;
  word-break: break-word;
}
.msg.me { align-self: flex-end; background: var(--primary-soft); color: #7A2E10; border-bottom-right-radius: 4px; white-space: pre-wrap; }
.msg.ai { align-self: flex-start; background: var(--surface); box-shadow: var(--shadow-card); border-bottom-left-radius: 4px; max-width: 92%; }
.artifact-row { display: flex; flex-wrap: wrap; gap: 8px; }
.artifact-card {
  display: flex;
  align-items: center;
  gap: 12px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 10px 12px;
  font-size: 13px;
  color: var(--ink-2);
  box-shadow: var(--shadow-card);
}
.msg.thinking { color: var(--ink-3); }
.agent-tag {
  display: inline-block;
  font-size: 11px;
  font-weight: 600;
  color: var(--primary);
  background: var(--primary-soft);
  border-radius: 6px;
  padding: 1px 6px;
  margin-bottom: 6px;
}
.tool-list { display: flex; flex-wrap: wrap; gap: 6px; }
.tool-card {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 5px 10px;
  font-size: 12px;
  color: var(--ink-2);
}
.tool-card i {
  width: 16px;
  height: 16px;
  border-radius: 5px;
  background: var(--info);
  color: #fff;
  display: grid;
  place-items: center;
  font-style: normal;
  font-size: 10px;
}
.tool-card.done i { background: var(--success); }
.tool-card em { color: var(--ink-3); font-style: normal; font-size: 11px; }
.caret {
  display: inline-block;
  width: 7px;
  height: 15px;
  background: var(--primary);
  border-radius: 1px;
  vertical-align: -2px;
  margin-left: 2px;
  animation: blink 1s steps(2) infinite;
}
@keyframes blink { 50% { opacity: 0; } }
.error-box {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  gap: 7px;
  background: var(--danger-soft);
  color: var(--danger);
  border-radius: 12px;
  padding: 9px 13px;
  font-size: 13px;
}
.input-bar {
  padding: 12px 14px;
  border-top: 1px solid var(--line);
  display: flex;
  gap: 10px;
  align-items: flex-end;
  background: var(--surface);
}
.input-bar textarea {
  flex: 1;
  resize: none;
  min-height: 44px;
  max-height: 120px;
  padding: 11px 12px;
  border: 1px solid var(--line);
  border-radius: 12px;
  font-size: 14px;
  line-height: 1.4;
  outline: none;
  font-family: inherit;
}
.input-bar textarea:focus { border-color: var(--primary); box-shadow: 0 0 0 3px rgba(255, 90, 31, .12); }
.memory-box {
  background: var(--surface-2);
  border-radius: 12px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.mem-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 8px 2px;
  border-bottom: 1px solid var(--line);
  font-size: 13px;
}
.mem-row:last-child { border-bottom: none; }
.mem-text { flex: 1; min-width: 0; line-height: 1.6; }
@media (max-width: 900px) {
  .coach-layout { height: calc(100vh - 190px); min-height: 440px; }
  .chat-panel { border-radius: 14px; }
  .msgs { padding: 12px; }
  .msg { max-width: 92%; }
}
</style>
