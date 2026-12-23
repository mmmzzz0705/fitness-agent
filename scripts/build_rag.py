"""把动作库 + 营养知识写入 Qdrant（幂等：每次重建集合）。

用法（在 agent-python 目录）：
  .venv/Scripts/python.exe ../scripts/build_rag.py
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "agent-python"))

from app import rag  # noqa: E402

INDEX = ROOT / "docs" / "data" / "exercises_zh_index.json"
TEXT = ROOT / "docs" / "data" / "exercises_zh_text.json"

NUTRITION_KB = [
    ("蛋白质摄入", "增肌期建议每日蛋白质摄入 1.6-2.2 g/kg 体重，减脂期可提高到 2.0-2.4 g/kg 以保留肌肉。分 3-5 餐摄入，每餐 25-40 g，训练后 1-2 小时内补充 25-40 g 优质蛋白（鸡胸肉、鸡蛋、鱼、乳清蛋白、豆制品）效果较好。"),
    ("热量盈余与缺口", "增肌建议每日热量盈余 200-400 kcal，体重每周增长 0.25-0.5 kg 为宜；减脂建议每日缺口 300-500 kcal，每周减重 0.5-1% 体重较安全。缺口过大容易掉肌肉和代谢下降。"),
    ("训练后营养窗口", "训练后 1-2 小时内摄入含碳水与蛋白质的餐食有助于恢复：碳水 0.5-1 g/kg 体重，蛋白质 0.3-0.4 g/kg 体重。全天总摄入比窗口时机更重要，不必焦虑错过窗口。"),
    ("碳水化合物", "碳水是力量训练的主要燃料，建议每日 3-5 g/kg 体重（增肌）或 2-3 g/kg（减脂）。训练前 1-2 小时可摄入 30-60 g 易消化碳水（香蕉、面包、燕麦）提升表现。"),
    ("脂肪摄入", "脂肪建议占每日总热量 20-30%，不低于 0.6-0.8 g/kg 体重，以维持激素水平。优先选择橄榄油、坚果、深海鱼、牛油果，减少反式脂肪和过多油炸食品。"),
    ("训练前饮食", "训练前 1-2 小时吃含碳水 + 少量蛋白的餐食，避免高脂高纤维导致胀气。若距离训练不足 1 小时，可只吃香蕉、面包或运动饮料。"),
    ("训练中补水", "训练中每 15-20 分钟补水 150-250 ml；超过 60 分钟的高强度训练可补充含电解质（钠、钾）的饮料。日常饮水量约 30-35 ml/kg 体重。"),
    ("睡眠与恢复", "每晚 7-9 小时睡眠是肌肉恢复和激素分泌的关键。睡眠不足会降低训练表现、增加饥饿感并影响增肌减脂效果。连续熬夜时应降低训练强度。"),
    ("渐进超负荷", "肌肉增长依赖渐进超负荷：每周在重量、次数、组数或密度上略微增加。常见做法是每组 6-12 次，当能标准完成目标次数上限时增加 2.5-5% 重量。"),
    ("每组次数与强度", "力量（1-5 次，85-95% 1RM）、增肌（6-12 次，67-85% 1RM）、耐力（12-20 次，<67% 1RM）。新手以 8-12 次、RPE 7-8 为主，动作标准优先于重量。"),
    ("RPE 与 RIR", "RPE（自觉用力程度）10 表示力竭，RPE 8 表示还能再做 2 次（RIR 2）。增肌训练多数组保持在 RPE 7-9 即可，不必每组力竭，可减少疲劳积累。"),
    ("训练频率", "每个肌群每周训练 2 次通常优于 1 次，总容量相同时效果更好。新手建议每周 3-4 次全身或上下肢分化；有经验者可采用推/拉/腿 3-6 天分化。"),
    ("组间休息", "大重量复合动作（深蹲、硬拉、卧推）组间休息 2-3 分钟；孤立动作 60-90 秒；减脂循环可缩短到 45-60 秒。休息不足会显著降低后续组的力量输出。"),
    ("热身与拉伸", "训练前做 5-10 分钟动态热身 + 目标动作的轻重量热身组（如 50% 重量做 8-10 次）。训练后做静态拉伸 5-10 分钟，每个部位 30 秒，帮助放松。"),
    ("延迟性肌肉酸痛", "DOMS 通常在训练后 24-72 小时出现，是正常现象，不代表训练有效。轻度酸痛可继续训练其他肌群或降低强度；若出现关节刺痛、肿胀应立即停止并就医。"),
    ("肌酸", "肌酸是最有效的运动补剂之一，每日 3-5 g 一水肌酸，无需冲击期，长期使用安全，可提升力量和肌肉量。训练前后均可，随餐吸收更好。"),
    ("咖啡因", "训练前 30-60 分钟摄入 3-6 mg/kg 咖啡因可提升力量和耐力表现。避免下午晚些时候摄入以免影响睡眠，每日不超过 400 mg。"),
    ("蛋白粉", "乳清蛋白粉是方便补齐蛋白质的食品而非药物，每勺约 20-25 g 蛋白。优先通过食物满足蛋白质需求，蛋白粉用于不方便吃够时补充。"),
    ("增肌期饮食结构", "每餐包含一掌心优质蛋白、一拳主食、两拳蔬菜、适量健康脂肪；训练日碳水可略高，休息日略低。体重增长过快（每周 >0.5 kg）应适当减少热量。"),
    ("减脂不掉肌肉", "减脂期保持较高蛋白质（2.0-2.4 g/kg）、维持力量训练强度、控制热量缺口在 300-500 kcal，并保证睡眠，可最大限度保留肌肉。避免极端节食。"),
    ("欺骗餐", "每周 1 次计划内的放松餐有助于长期坚持，但不应变成暴食日。控制总量，优先保证蛋白质和蔬菜，不必因一次放纵而自责或过度补偿节食。"),
    ("体重与体脂测量", "每天固定时间（晨起空腹如厕后）称重，取一周平均值看趋势，单日波动多为水分。体脂秤误差较大，建议结合腰围和照片判断。"),
    ("训练前禁食训练", "空腹训练对短时间中低强度有氧影响不大，但力量训练表现可能下降。如选择空腹训练，可补充 10-20 g 蛋白或少量快碳。"),
    ("新手计划原则", "新手前 3-6 个月以全身或上下肢分化、复合动作为主，每周 3 次，重点掌握深蹲、硬拉、卧推、划船、推举等动作模式，循序渐进增加重量。"),
    ("平台期突破", "遇到平台期先检查：睡眠、蛋白质与总热量、训练容量是否真的渐进、是否连续同一计划超过 8-12 周。可尝试减载一周（降低 40-50% 容量）后再加重。"),
    ("有氧与力量顺序", "同一次训练中建议先力量后有氧，避免有氧消耗糖原影响力量表现。减脂期可每周安排 2-3 次中低强度有氧（快走、椭圆机）每次 20-40 分钟。"),
    ("女性训练误区", "女性做力量训练不会轻易练成'肌肉女'，适度力量训练有助于塑形、提高代谢和骨密度。训练原则与男性一致，按个人目标调整容量与热量即可。"),
    ("酒精与训练", "酒精会抑制蛋白质合成、影响睡眠和恢复，训练前后应尽量避免。社交场合尽量控制总量，并注意补充水分。"),
    ("补剂优先级", "优先级：肌酸 > 蛋白粉（饮食蛋白不足时）> 咖啡因 > 维生素 D / 鱼油（饮食不足时）。其他多数补剂证据不足，不必浪费预算。"),
]


def main():
    idx = json.loads(INDEX.read_text(encoding="utf-8"))
    text = json.loads(TEXT.read_text(encoding="utf-8"))
    dicts = idx["dicts"]
    names = idx["names"]

    # 复用 import 脚本的分类函数
    sys.path.insert(0, str(ROOT / "scripts"))
    from import_exercises_zh import classify  # noqa: E402

    print("recreating collections...")
    rag.recreate_collection(rag.EXERCISE_COLLECTION)
    rag.recreate_collection(rag.NUTRITION_COLLECTION)
    rag.ensure_collection(rag.MEMORY_COLLECTION)

    # 动作知识库
    points = []
    batch_texts = []
    batch_meta = []
    for item in idx["items"]:
        ex_id, name_en, body_part, equipment, target, muscle_group, media_id, secondary = item
        name_zh = names.get(ex_id) or name_en
        big, sub = classify(target, name_en, name_zh)
        steps = text.get(ex_id) or []
        doc = (
            f"{name_zh}（{name_en}）\n"
            f"部位：{big} · {sub}\n"
            f"器械：{dicts['equipment'].get(equipment, equipment)}\n"
            f"要领：{' '.join(steps)[:700]}"
        )
        batch_texts.append(doc)
        batch_meta.append({
            "exercise_id": int(ex_id),
            "name": name_zh,
            "name_en": name_en,
            "body_part": big,
            "sub_muscle": sub,
            "equipment": dicts["equipment"].get(equipment, equipment),
            "text": doc,
        })
        if len(batch_texts) >= 16:
            vecs = rag.embed(batch_texts)
            points += [{"id": m["exercise_id"], "vector": v, "payload": m} for m, v in zip(batch_meta, vecs)]
            print(f"  exercises embedded: {len(points)}", flush=True)
            batch_texts, batch_meta = [], []
    if batch_texts:
        vecs = rag.embed(batch_texts)
        points += [{"id": m["exercise_id"], "vector": v, "payload": m} for m, v in zip(batch_meta, vecs)]
    rag.upsert(rag.EXERCISE_COLLECTION, points)
    print(f"exercise_kb: {len(points)} points")

    # 营养知识库
    nut_texts = [f"{t}：{c}" for t, c in NUTRITION_KB]
    nut_vecs = rag.embed(nut_texts)
    nut_points = [
        {"id": i + 1, "vector": v, "payload": {"topic": NUTRITION_KB[i][0], "text": nut_texts[i]}}
        for i, v in enumerate(nut_vecs)
    ]
    rag.upsert(rag.NUTRITION_COLLECTION, nut_points)
    print(f"nutrition_kb: {len(nut_points)} points")


if __name__ == "__main__":
    main()
