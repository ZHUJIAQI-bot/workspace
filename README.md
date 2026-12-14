# Meal Rescue 校园余量餐食预约平台

期末命题 8 的完整实现，采用 Servlet、JSP-free 静态前端、H2 数据库和 RESTful JSON API。

![学生端界面](docs/screenshots/student.png)

## 角色与演示账号

| 角色 | 用户名 | 密码 |
|---|---|---|
| 学生 | `student` / `student2` | `123456` |
| 商家 | `merchant` | `123456` |
| 管理员 | `admin` | `123456` |

## 核心流程

- 学生按校区、最大步行时间和饮食偏好筛选餐食。
- 预约时在数据库事务中锁定库存，最后一份只能由一人获得。
- 库存耗尽后可加入候补；预约取消或超时释放时自动递补。
- 预约生成一次性六位取餐码，商家核销后不可重复使用。
- 后台线程每 15 秒检查超时预约，释放库存并尝试候补递补。
- 核销与超时处理通过行锁串行化，只允许一种状态变更成功。
- 管理员查看用户、商家、餐食、预约、核销和候补统计。

## 角色界面

学生端支持按校区、步行时间和饮食标签筛选，并可预约或加入候补。

| 商家端 | 管理员端 |
|---|---|
| ![商家端](docs/screenshots/merchant.png) | ![管理员端](docs/screenshots/admin.png) |

移动端采用单列布局：

![学生端移动布局](docs/screenshots/student-mobile.png)

## 本地运行

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\verify.ps1
```

默认复用同级目录 `course-selection-system/tools/tomcat`。也可以用
`CATALINA_HOME` 指向其他 Tomcat 9。

访问地址：

```text
http://localhost:8080/meal-rescue/
```

## 技术结构

```text
meal-rescue/
├─ src/main/java/com/example/rest/
│  ├─ MealApiServlet.java        REST API 与角色权限
│  ├─ MealDatabase.java          数据库、事务、候补递补
│  ├─ MealContextListener.java   初始化和超时任务
│  ├─ JsonUtil.java
│  └─ PasswordUtil.java
├─ src/main/frontend/            HTML/CSS/JavaScript
└─ src/main/webapp/WEB-INF/lib/  H2 与 Gson
```
