-- ============================================================================
-- V4: 商城演示数据（分类 / 商品 / SKU / 秒杀场次 / 优惠券模板）
-- 说明：演示用，固定主键便于前端与压测脚本引用；可按需在管理端修改
-- ============================================================================

INSERT INTO mall_category (id, name, icon, sort_order, status) VALUES
  (1, '蛋白补剂', 'FlaskConical', 1, 1),
  (2, '训练装备', 'Dumbbell', 2, 1),
  (3, '运动服饰', 'Shirt', 3, 1),
  (4, '会员与课程', 'Crown', 4, 1);

INSERT INTO mall_product (id, category_id, name, subtitle, description, cover_url, images, product_type, virtual_type, membership_days, status, sales) VALUES
  (101, 1, '乳清蛋白粉', '每份 24g 蛋白 · 低脂低糖', '分离乳清 + 浓缩乳清复配，训练后 30 分钟内补充，帮助肌肉修复与合成。', '/mall/protein.svg', '["/mall/protein.svg"]', 'PHYSICAL', NULL, NULL, 1, 128),
  (102, 1, '肌酸一水合物', '提升力量与爆发力', '纯肌酸一水合物，每日 3-5g，配合训练提升力量输出与训练容量。', '/mall/creatine.svg', '["/mall/creatine.svg"]', 'PHYSICAL', NULL, NULL, 1, 96),
  (103, 2, '可调节哑铃', '家用训练 · 快速调节重量', '旋钮式快速调节，单只 2.5-20kg 可调，适合居家力量训练。', '/mall/dumbbell.svg', '["/mall/dumbbell.svg"]', 'PHYSICAL', NULL, NULL, 1, 45),
  (104, 2, '防滑健身手套', '护掌防滑 · 透气排汗', '加厚掌垫防起茧，手背透气网布，适合大重量拉类动作。', '/mall/gloves.svg', '["/mall/gloves.svg"]', 'PHYSICAL', NULL, NULL, 1, 73),
  (105, 3, '速干训练 T 恤', '吸湿速干 · 弹力面料', '轻量速干面料，训练出汗不粘身，日常通勤也可穿。', '/mall/tshirt.svg', '["/mall/tshirt.svg"]', 'PHYSICAL', NULL, NULL, 1, 61),
  (106, 4, 'Fitness Agent 会员', '解锁进阶计划与数据分析', '会员有效期内可使用全部进阶训练计划、深度数据分析与专属营养建议。', '/mall/membership.svg', '["/mall/membership.svg"]', 'VIRTUAL', 'MEMBERSHIP', 30, 1, 210),
  (107, 4, '8 周增肌训练计划', '四分化 · 渐进超负荷', '面向中级训练者的 8 周增肌计划，含动作选择、组次安排与每周进阶规则。', '/mall/plan.svg', '["/mall/plan.svg"]', 'VIRTUAL', 'PLAN', NULL, 1, 88),
  (108, 4, '核心稳定训练课程', '12 讲视频课 · 终身可看', '从呼吸、骨盆控制到抗旋转训练，系统提升核心稳定性，降低腰背受伤风险。', '/mall/course.svg', '["/mall/course.svg"]', 'VIRTUAL', 'COURSE', NULL, 1, 52);

INSERT INTO mall_sku (id, product_id, name, spec, price, original_price, stock, image_url, status) VALUES
  (1001, 101, '香草味 1kg', '{"口味":"香草","规格":"1kg"}', 199.00, 239.00, 500, '/mall/protein.svg', 1),
  (1002, 101, '巧克力味 1kg', '{"口味":"巧克力","规格":"1kg"}', 199.00, 239.00, 500, '/mall/protein.svg', 1),
  (1003, 101, '香草味 2kg', '{"口味":"香草","规格":"2kg"}', 359.00, 429.00, 200, '/mall/protein.svg', 1),
  (1004, 102, '原味 300g', '{"口味":"原味","规格":"300g"}', 89.00, 109.00, 800, '/mall/creatine.svg', 1),
  (1005, 103, '单只装 20kg', '{"数量":"单只"}', 299.00, 359.00, 100, '/mall/dumbbell.svg', 1),
  (1006, 103, '一对装 20kg×2', '{"数量":"一对"}', 569.00, 699.00, 60, '/mall/dumbbell.svg', 1),
  (1007, 104, 'M 码', '{"尺码":"M"}', 59.00, 79.00, 300, '/mall/gloves.svg', 1),
  (1008, 104, 'L 码', '{"尺码":"L"}', 59.00, 79.00, 300, '/mall/gloves.svg', 1),
  (1009, 105, '黑色 L', '{"颜色":"黑色","尺码":"L"}', 89.00, 129.00, 200, '/mall/tshirt.svg', 1),
  (1010, 105, '白色 XL', '{"颜色":"白色","尺码":"XL"}', 89.00, 129.00, 200, '/mall/tshirt.svg', 1),
  (1011, 106, '月卡 30 天', '{"周期":"30 天"}', 29.90, 39.00, 99999, '/mall/membership.svg', 1),
  (1012, 106, '季卡 90 天', '{"周期":"90 天"}', 79.00, 117.00, 99999, '/mall/membership.svg', 1),
  (1013, 106, '年卡 365 天', '{"周期":"365 天"}', 268.00, 468.00, 99999, '/mall/membership.svg', 1),
  (1014, 107, '标准版', '{"版本":"标准版"}', 49.00, 99.00, 99999, '/mall/plan.svg', 1),
  (1015, 108, '标准版', '{"版本":"标准版"}', 99.00, 199.00, 99999, '/mall/course.svg', 1);

-- 演示秒杀场次：迁移执行时刻起 24 小时内有效（保证部署后可直接演示/压测）
INSERT INTO mall_seckill_session (id, name, start_time, end_time, status) VALUES
  (1, '限时秒杀场', DATE_SUB(NOW(), INTERVAL 1 HOUR), DATE_ADD(NOW(), INTERVAL 24 HOUR), 1);

INSERT INTO mall_seckill_item (id, session_id, sku_id, product_id, seckill_price, stock, sold, limit_per_user, sort_order, status) VALUES
  (1, 1, 1001, 101, 99.00, 100, 0, 1, 1, 1),
  (2, 1, 1005, 103, 149.00, 50, 0, 1, 2, 1),
  (3, 1, 1011, 106, 9.90, 100, 0, 1, 3, 1);

INSERT INTO mall_coupon_template (id, name, type, threshold_amount, discount_amount, discount_rate, max_discount, total, claimed, per_user_limit, valid_days, start_time, end_time, status) VALUES
  (1, '新人无门槛 5 元券', 'NO_THRESHOLD', 0.00, 5.00, NULL, NULL, 1000, 0, 1, 7, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 30 DAY), 1),
  (2, '满 99 减 10', 'FULL_REDUCTION', 99.00, 10.00, NULL, NULL, 500, 0, 2, 7, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 30 DAY), 1),
  (3, '满 50 享 85 折', 'DISCOUNT', 50.00, NULL, 0.85, 20.00, 200, 0, 1, 7, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 30 DAY), 1);
