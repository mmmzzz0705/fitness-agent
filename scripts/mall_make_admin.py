"""将已有用户提升为商城管理员（管理端接口 / admin-vue 需要 user.role = ADMIN）。

用法：
  agent-python/.venv/Scripts/python.exe scripts/mall_make_admin.py <username>

可选环境变量：MYSQL_HOST(127.0.0.1) MYSQL_PORT(3307) MYSQL_USER(root) MYSQL_PASSWORD(root123) MYSQL_DB(fitness)
"""
import os
import sys

import pymysql


def main():
    if len(sys.argv) < 2:
        print("usage: python scripts/mall_make_admin.py <username>")
        sys.exit(1)
    username = sys.argv[1].strip()
    conn = pymysql.connect(
        host=os.environ.get("MYSQL_HOST", "127.0.0.1"),
        port=int(os.environ.get("MYSQL_PORT", "3307")),
        user=os.environ.get("MYSQL_USER", "root"),
        password=os.environ.get("MYSQL_PASSWORD", "root123"),
        database=os.environ.get("MYSQL_DB", "fitness"),
        charset="utf8mb4",
        autocommit=True,
    )
    try:
        with conn.cursor() as cur:
            cur.execute("UPDATE `user` SET role = 'ADMIN' WHERE username = %s", (username,))
            print(f"updated {cur.rowcount} row(s): {username} -> ADMIN")
    finally:
        conn.close()


if __name__ == "__main__":
    main()
