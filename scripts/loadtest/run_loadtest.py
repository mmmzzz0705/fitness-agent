"""一键压测：准备数据 → 运行 JMeter → 验收，输出 JTL / HTML 报告 / 验收报告。

用法（在仓库根目录执行）：
  agent-python\\.venv\\Scripts\\python.exe scripts\\loadtest\\run_loadtest.py seckill
  agent-python\\.venv\\Scripts\\python.exe scripts\\loadtest\\run_loadtest.py normal

默认在与后端同一个 Docker 网络内启动临时 JMeter 容器（镜像复用后端已拉取的 eclipse-temurin:21-jre），
避免 Docker Desktop（Windows）把 1000 并发连接经 localhost 端口转发带来的额外延迟；
如果 JMeter 已装在本机，可加 --local 直连 http://localhost:8080。

常用选项：
  --users N / --stock N / --sku-id N   透传给数据准备脚本（秒杀默认 1000/100，普通下单默认 200）
  --skip-prepare                       跳过数据准备（复用已有 CSV / run.json）
  --local                              使用本机 JMeter 直连（不经过容器）
  --jmeter-dir PATH                    JMeter 安装目录（默认 $JMETER_HOME 或 D:/JavaTools/apache-jmeter-5.6.3）
  --network NAME                       Docker 网络（默认 fitness-agent_default）
  --image NAME                         JMeter 运行镜像（默认 eclipse-temurin:21-jre）
  --tag NAME                           输出文件名后缀（默认时间戳）
"""
import argparse
import datetime
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
DATA_REL = "scripts/loadtest/data"
DEFAULT_JMETER_DIR = "D:/JavaTools/apache-jmeter-5.6.3"


def run(cmd, cwd=ROOT):
    print("$", " ".join(str(c) for c in cmd))
    return subprocess.run(cmd, cwd=cwd).returncode


def main():
    ap = argparse.ArgumentParser(description="商城压测一键执行")
    ap.add_argument("scene", choices=["seckill", "normal"])
    ap.add_argument("--users", type=int, default=None)
    ap.add_argument("--stock", type=int, default=None)
    ap.add_argument("--sku-id", type=int, default=None)
    ap.add_argument("--skip-prepare", action="store_true")
    ap.add_argument("--local", action="store_true")
    ap.add_argument("--jmeter-dir", default=os.environ.get("JMETER_HOME", DEFAULT_JMETER_DIR))
    ap.add_argument("--network", default="fitness-agent_default")
    ap.add_argument("--image", default="eclipse-temurin:21-jre")
    ap.add_argument("--tag", default=None)
    args = ap.parse_args()

    seckill = args.scene == "seckill"
    tag = args.tag or datetime.datetime.now().strftime("%m%d-%H%M%S")
    jmx = "mall-seckill.jmx" if seckill else "mall-normal-order.jmx"
    csv_name = "seckill-users.csv" if seckill else "normal-users.csv"
    jtl_rel = f"{DATA_REL}/{args.scene}-result-{tag}.jtl"
    report_rel = f"{DATA_REL}/{args.scene}-report-{tag}"
    log_rel = f"{DATA_REL}/jmeter-{args.scene}-{tag}.log"
    verify_report = os.path.join(HERE, "data", f"{args.scene}-verify-report-{tag}.md")

    # 1. 准备数据
    if not args.skip_prepare:
        prep = [sys.executable, os.path.join(HERE, "prepare_seckill_test.py" if seckill else "prepare_normal_test.py")]
        if args.users:
            prep += ["--users", str(args.users)]
        if args.stock and seckill:
            prep += ["--stock", str(args.stock)]
        if args.sku_id:
            prep += ["--sku-id", str(args.sku_id)]
        if run(prep) != 0:
            raise SystemExit("数据准备失败")

    users = args.users
    if users is None:
        run_json = os.path.join(HERE, "data", "seckill-run.json" if seckill else "normal-run.json")
        import json
        with open(run_json, encoding="utf-8") as f:
            users = int(json.load(f)["users"])

    sample_vars = ("userId,requestId,bizCode,orderStatus,orderMsg" if seckill
                   else "userId,requestId,bizCode,orderNo,orderMsg")

    # 2. 运行 JMeter
    if args.local:
        exe = os.path.join(args.jmeter_dir, "bin", "jmeter.bat" if os.name == "nt" else "jmeter")
        if not os.path.exists(exe):
            raise SystemExit(f"未找到本机 JMeter：{exe}（用 --jmeter-dir 指定，或去掉 --local 走容器执行）")
        env = os.environ.copy()
        env["HEAP"] = "-Xms1g -Xmx2g"
        cmd = [
            exe, "-n", "-t", os.path.join("scripts", "loadtest", jmx),
            "-l", jtl_rel, "-e", "-o", report_rel, "-j", log_rel,
            "-Jhost=localhost", "-Jport=8080", f"-Jthreads={users}", "-Jloops=1",
            f"-JcsvFile={os.path.join(HERE, 'data', csv_name)}",
            "-Jhttpclient4.max_pool_size=1500", f"-Jsample_variables={sample_vars}",
        ]
        print("提示：本机直连经 Docker Desktop 端口转发，1000 并发下延迟会明显高于同网络容器执行。")
        code = subprocess.run(cmd, cwd=ROOT, env=env).returncode
    else:
        if not os.path.isdir(args.jmeter_dir):
            raise SystemExit(f"未找到 JMeter 目录：{args.jmeter_dir}（用 --jmeter-dir 指定）")
        cmd = [
            "docker", "run", "--rm", "--network", args.network,
            "-v", f"{args.jmeter_dir}:/jmeter:ro",
            "-v", f"{ROOT}:/work", "-w", "/work",
            args.image,
            "java", "-Xms1g", "-Xmx2g", "-Dfile.encoding=UTF-8", "-jar", "/jmeter/bin/ApacheJMeter.jar",
            "-n", "-t", f"scripts/loadtest/{jmx}",
            "-l", jtl_rel, "-e", "-o", report_rel, "-j", log_rel,
            "-Jhost=backend", "-Jport=8080", f"-Jthreads={users}", "-Jloops=1",
            f"-JcsvFile={DATA_REL}/{csv_name}",
            "-Jhttpclient4.max_pool_size=1500", f"-Jsample_variables={sample_vars}",
        ]
        code = run(cmd)
    if code != 0:
        raise SystemExit(f"JMeter 执行失败（exit={code}），日志见 {log_rel}")

    # 3. 验收
    verify = [sys.executable, os.path.join(HERE, "verify_seckill.py" if seckill else "verify_normal.py"),
              "--jtl", jtl_rel, "--report", verify_report]
    vcode = run(verify)
    print(f"\nHTML 报告：{os.path.join(ROOT, report_rel, 'index.html')}")
    print(f"验收报告：{verify_report}")
    sys.exit(vcode)


if __name__ == "__main__":
    main()
