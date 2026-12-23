import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[2] / "scripts"))

from import_exercises_zh import classify  # noqa: E402


def test_chest_subdivision():
    assert classify("pectorals", "incline barbell bench press", "上斜杠铃卧推") == ("胸", "上胸")
    assert classify("pectorals", "decline dumbbell press", "下斜哑铃卧推") == ("胸", "下胸")
    assert classify("pectorals", "barbell bench press", "杠铃卧推") == ("胸", "中胸")


def test_shoulder_subdivision():
    assert classify("delts", "lateral raise", "侧平举") == ("肩", "中束")
    assert classify("delts", "rear delt fly", "反向飞鸟") == ("肩", "后束")
    assert classify("delts", "front raise", "前平举") == ("肩", "前束")
    assert classify("delts", "barbell overhead press", "杠铃推举") == ("肩", "综合")


def test_arms_and_back():
    assert classify("biceps", "dumbbell curl", "哑铃弯举") == ("手臂", "二头肌")
    assert classify("triceps", "rope pushdown", "绳索下压") == ("手臂", "三头肌")
    assert classify("lats", "lat pulldown", "高位下拉") == ("背", "背阔肌")
    assert classify("upper back", "seated row", "坐姿划船") == ("背", "中背")
    assert classify("traps", "shrug", "耸肩") == ("背", "斜方肌")
    assert classify("spine", "back extension", "背伸") == ("背", "下背")


def test_core_and_fallback():
    assert classify("abs", "crunch", "卷腹") == ("核心", "腹肌")
    assert classify("abs", "russian twist", "俄罗斯转体") == ("核心", "腹斜肌")
    assert classify("cardiovascular system", "jogging", "慢跑") == ("有氧", "有氧")
    assert classify("unknown-target", "x", "x") == ("其他", "其他")
