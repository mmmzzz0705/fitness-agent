package com.fitness.exercise;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface ExerciseMapper extends BaseMapper<Exercise> {

    @Select("""
            <script>
            SELECT id, name, name_en AS nameEn, primary_muscle AS primaryMuscle,
                   body_part AS bodyPart, sub_muscle AS subMuscle,
                   equipment, image_url AS imageUrl
            FROM exercise
            WHERE (is_custom = 0 OR created_by = #{userId})
            <if test="keyword != null">
              AND (name LIKE CONCAT('%', #{keyword}, '%') OR name_en LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            ORDER BY FIELD(body_part, '胸','背','肩','手臂','腿臀','核心','有氧','其他'),
                     FIELD(sub_muscle, '上胸','中胸','下胸','背阔肌','中背','下背','斜方肌',
                           '前束','中束','后束','综合','二头肌','三头肌','前臂',
                           '股四头肌','腘绳肌','臀肌','小腿','内收肌','外展肌',
                           '腹肌','腹斜肌','有氧','其他'),
                     name
            </script>
            """)
    List<Map<String, Object>> pickerRows(@Param("userId") Long userId, @Param("keyword") String keyword);
}
