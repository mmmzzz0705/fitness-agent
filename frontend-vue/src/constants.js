export const BODY_PARTS = {
  胸: ['上胸', '中胸', '下胸'],
  背: ['背阔肌', '中背', '下背', '斜方肌'],
  肩: ['前束', '中束', '后束', '综合'],
  手臂: ['二头肌', '三头肌', '前臂'],
  腿臀: ['股四头肌', '腘绳肌', '臀肌', '小腿', '内收肌', '外展肌'],
  核心: ['腹肌', '腹斜肌'],
  有氧: ['有氧'],
}

export const BODY_PART_LIST = Object.keys(BODY_PARTS)

export const EQUIPMENT_LIST = [
  '徒手', '哑铃', '绳索', '杠铃', '器械', '弹力带', '史密斯机', '壶铃', '负重', '瑞士球',
  '曲杆杠铃', '辅助', '雪橇机', '药球', '爬绳', '滚轮', '阻力带', '波速球', '奥杆', '腹肌轮',
  '锤式器械', '椭圆机', '动感单车', '踏步机', '轮胎', '六角杠铃', '上肢功率车', '滑雪机',
]

/** 器械大类（用于动作库/选择器/更换动作的快捷筛选） */
export const EQUIPMENT_GROUPS = [
  { key: '', label: '全部器械', items: [] },
  { key: 'bodyweight', label: '徒手', items: ['徒手'] },
  { key: 'dumbbell', label: '哑铃', items: ['哑铃'] },
  { key: 'barbell', label: '杠铃', items: ['杠铃', '曲杆杠铃', '奥杆', '六角杠铃'] },
  { key: 'machine', label: '固定器械', items: ['器械', '史密斯机', '锤式器械', '辅助'] },
  { key: 'cable', label: '绳索', items: ['绳索'] },
  { key: 'band', label: '弹力带', items: ['弹力带', '阻力带'] },
  { key: 'kettlebell', label: '壶铃', items: ['壶铃'] },
  { key: 'cardio', label: '有氧器械', items: ['椭圆机', '动感单车', '踏步机', '上肢功率车', '滑雪机'] },
  { key: 'other', label: '其他', items: ['负重', '瑞士球', '雪橇机', '药球', '爬绳', '滚轮', '腹肌轮', '波速球', '轮胎'] },
]

export const equipmentGroupItems = (key) => EQUIPMENT_GROUPS.find((g) => g.key === key)?.items || []
export const inEquipmentGroup = (equipment, key) => {
  if (!key) return true
  return equipmentGroupItems(key).includes(equipment)
}

export const muscleLabel = (k) => k || '-'
export const equipmentLabel = (k) => k || '-'
