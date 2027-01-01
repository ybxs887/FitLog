# FitLog Notices / 版权与来源说明

本项目为个人非商业使用的专属健身 Android 应用（包名 `com.personal.fitlog`，代码原生 Kotlin + Jetpack Compose 编写）。

## 1. 动作文本目录（中文名称、描述与分步教学）
- 来源：openGym exercise catalogue (`catalogue/i18n/zh.json` 与 `catalogue/exercises/*.json`)
  仓库：https://github.com/DuarteSantos8/openGym
- 版权：© Duarte Santos & openGym contributors
- 许可：GNU Affero General Public License v3.0 (AGPL-3.0)。本项目保留原版权声明并按 AGPL-3.0 提供完整源代码（见本目录源码及 `LICENSE` 文件）。

## 2. 动作双帧示范图
- 来源：yuhonas/free-exercise-db (https://github.com/yuhonas/free-exercise-db)
- 许可：Unlicense（公有领域 Public Domain），已转换为 WebP 格式打包至 `app/src/main/assets/exercises/`。

## 3. 未打包 Gym Visual 媒体声明
- openGym 仓库内的动画与静态图版权归 © Aliaksandr Makatserchyk, Gym visual (gymvisual.com) 所有。
- 根据 `catalogue/media/NOTICE.md` 专项许可条款，Gym Visual 媒体仅限 openGym 应用本身使用，第三方独立应用不得提取或打包分发。
- 本 App **未包含任何 Gym Visual 图片、GIF、WebP 或 MP4 媒体**。App 提供「绑定本地视频/动图」入口，供用户在个人设备上自行关联本地文件（仅限个人本地使用，不参与任何网络分发）。




=====================================================================
Human body muscle outline geometry (app/src/main/assets/body_map.json)
Derived from MuscleMap by Melih Colpan (via openGym body-paths.js).
License: MIT License (geometry only — NO Gym Visual exercise images included)
=====================================================================
MIT License

Copyright (c) 2026 Melih Colpan

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

=====================================================================
Muscle target / secondary muscle tags & muscle session builder concepts
Origin: openGym (AGPL-3.0, Duarte Santos) and ExerciseDB v1 dataset
(exercisedb.dev / hasaneyldrm/exercises-dataset, MIT License).
=====================================================================
ExerciseDB v1 MIT License — Copyright (c) 2026 Hasan Emir Yildirim

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.

=====================================================================
Additional exercise photos (from free-exercise-db) are in the public domain
under the Unlicense. Chinese equipment guides, muscle function notes and
equipment vector icons are original works written/drawn for FitLog.
No Gym Visual images are bundled (Gym Visual images are proprietary to openGym).
=====================================================================


=====================================================================
IMPORTANT UPDATE (Exercise reference images copyright honesty)
=====================================================================
1) Exercise text/metadata JSON schema derives in part from free-exercise-db (JSON data is Unlicense)
   and openGym (AGPL-3.0, see above). All Chinese coaching steps were rewritten for FitLog.
2) Free-exercise-db's own maintainer and upstream wrkout/exercises.json authors have publicly stated
   that the exercise photos were scraped from the internet and their copyright is NOT free/Unlicense
   (see free-exercise-db issues #2 & #13, wrkout/exercises.json issue #305).
3) At the user's explicit instruction, reference demonstration images from that local dataset are
   used strictly for the user's PRIVATE, PERSONAL, NON-COMMERCIAL use. Do NOT redistribute commercially.
   Where no suitable photo exists, FitLog uses its own original Canvas two-pose schematics. Users may
   also bind their own local videos/images (stored locally only, never uploaded or bundled).
=====================================================================
