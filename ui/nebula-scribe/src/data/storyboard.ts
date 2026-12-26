import type { StoryboardEpisode } from '../types/storyboard'

/**
 * 本地假数据：短剧分镜集（与 mockWorks 第一章正文 5 段、mockTimelineEvents、mockCastingGroups 精准对齐）。
 */

interface FramePlateSpec {
  code: string
  title: string
  shotMeta: string
  beat: string
  palette: [string, string, string]
  scene: 'rain_street' | 'eaves_wait' | 'blade_hand' | 'dialogue_ots' | 'drum_tower' | 'cliffhanger_eye'
}

const escapeXml = (text: string) =>
  text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')

const sceneArt = (kind: FramePlateSpec['scene'], accent: string) => {
  switch (kind) {
    case 'rain_street':
      return `
        <g opacity="0.9">
          <line x1="65" y1="70" x2="42" y2="210" stroke="#94a3b8" stroke-opacity="0.35" stroke-width="1.5"/>
          <line x1="145" y1="60" x2="122" y2="220" stroke="#94a3b8" stroke-opacity="0.28" stroke-width="1.5"/>
          <line x1="255" y1="75" x2="232" y2="230" stroke="#94a3b8" stroke-opacity="0.35" stroke-width="1.5"/>
          <circle cx="180" cy="185" r="24" fill="#f59e0b" fill-opacity="0.28"/>
          <circle cx="180" cy="185" r="8" fill="#fbbf24"/>
          <path d="M24 310 L145 235 L215 235 L336 310 Z" fill="${accent}" fill-opacity="0.16" stroke="${accent}" stroke-opacity="0.45"/>
        </g>`
    case 'eaves_wait':
      return `
        <g opacity="0.92">
          <path d="M20 110 L210 110 L170 142 L20 142 Z" fill="${accent}" fill-opacity="0.24" stroke="${accent}" stroke-width="1.5"/>
          <circle cx="122" cy="192" r="22" fill="${accent}" fill-opacity="0.35" stroke="${accent}" stroke-width="2"/>
          <path d="M90 292 C92 225 152 225 154 292 Z" fill="${accent}" fill-opacity="0.22" stroke="${accent}" stroke-width="2"/>
          <rect x="242" y="168" width="62" height="106" rx="4" fill="#f59e0b" fill-opacity="0.16" stroke="#fbbf24" stroke-opacity="0.55"/>
        </g>`
    case 'blade_hand':
      return `
        <g opacity="0.95">
          <path d="M58 265 L235 162 L254 190 L76 294 Z" fill="${accent}" fill-opacity="0.28" stroke="${accent}" stroke-width="2.2"/>
          <line x1="235" y1="162" x2="262" y2="198" stroke="#f8fafc" stroke-width="2.5" stroke-dasharray="5 3"/>
          <circle cx="145" cy="222" r="36" fill="none" stroke="#f8fafc" stroke-opacity="0.35" stroke-dasharray="4 4"/>
        </g>`
    case 'dialogue_ots':
      return `
        <g opacity="0.92">
          <path d="M20 320 C24 220 128 220 132 320 Z" fill="#0f172a" stroke="${accent}" stroke-opacity="0.45"/>
          <circle cx="238" cy="182" r="32" fill="${accent}" fill-opacity="0.28" stroke="${accent}" stroke-width="2"/>
          <path d="M188 308 C192 238 284 238 288 308 Z" fill="${accent}" fill-opacity="0.18" stroke="${accent}" stroke-width="2"/>
        </g>`
    case 'drum_tower':
      return `
        <g opacity="0.92">
          <path d="M90 296 L108 182 L252 182 L270 296 Z" fill="${accent}" fill-opacity="0.18" stroke="${accent}" stroke-width="2"/>
          <path d="M72 182 L180 124 L288 182 Z" fill="${accent}" fill-opacity="0.28" stroke="${accent}" stroke-width="2"/>
          <circle cx="180" cy="230" r="24" fill="none" stroke="#f43f5e" stroke-width="2.5" stroke-dasharray="6 5"/>
          <text x="180" y="236" text-anchor="middle" fill="#fda4af" font-size="18" font-weight="700">×</text>
        </g>`
    default:
      return `
        <g opacity="0.95">
          <ellipse cx="180" cy="206" rx="92" ry="44" fill="${accent}" fill-opacity="0.2" stroke="${accent}" stroke-width="2.2"/>
          <circle cx="180" cy="206" r="24" fill="${accent}" fill-opacity="0.52"/>
          <circle cx="186" cy="198" r="6" fill="#ffffff"/>
        </g>`
  }
}

export const buildShotFrameSvg = (spec: FramePlateSpec): string => {
  const [bgA, bgB, accent] = spec.palette
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="360" height="480" viewBox="0 0 360 480">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="${bgA}"/>
      <stop offset="100%" stop-color="${bgB}"/>
    </linearGradient>
  </defs>
  <rect width="360" height="480" fill="url(#bg)"/>
  <g stroke="#ffffff" stroke-opacity="0.06">
    <line x1="120" y1="0" x2="120" y2="480"/>
    <line x1="240" y1="0" x2="240" y2="480"/>
    <line x1="0" y1="160" x2="360" y2="160"/>
    <line x1="0" y1="320" x2="360" y2="320"/>
  </g>
  <rect x="16" y="16" width="328" height="448" rx="12" fill="none" stroke="${accent}" stroke-opacity="0.32" stroke-width="1.2"/>
  <text x="32" y="46" fill="${accent}" font-family="ui-monospace, monospace" font-size="13" font-weight="700">${escapeXml(spec.code)}</text>
  <text x="328" y="46" text-anchor="end" fill="#e2e8f0" font-family="system-ui, sans-serif" font-size="12">${escapeXml(spec.beat)}</text>
  ${sceneArt(spec.scene, accent)}
  <g transform="translate(32, 386)">
    <text x="0" y="0" fill="#f8fafc" font-family="Georgia, serif" font-size="20" font-weight="700">${escapeXml(spec.title)}</text>
    <text x="0" y="24" fill="#cbd5e1" font-family="system-ui, sans-serif" font-size="12">${escapeXml(spec.shotMeta)}</text>
  </g>
</svg>`
  return `data:image/svg+xml;charset=UTF-8,${encodeURIComponent(svg)}`
}

export const mockStoryboardEpisodes: StoryboardEpisode[] = [
  {
    id: 'ep-1',
    workId: 1,
    episodeNo: 1,
    title: '第 1 集 · 子时漏更',
    chapterIds: [1001],
    timelineEventIds: [103, 101],
    aspectRatio: '9:16',
    targetDurationSec: 30,
    hook: '子时暴雨青石长街，守夜人孤灯被雨丝割碎，更鼓声里埋下「十七天少敲一记」的诡异异象。',
    climax: '身后神秘女声点破「等的人不会来」，沈砚手按三年前断刀冷静反击。',
    cliffhanger: '第三声更鼓骤然缺席，沈砚在暴雨中缓缓回头——雨珠滑过冷峻下颌，字幕弹出悬念钩子。',
    updateTime: '2026-08-12 14:20:00',
    shots: [
      {
        id: 'shot-101',
        sortOrder: 1000,
        durationSec: 4,
        shotSize: 'wide',
        cameraMove: 'push_in',
        cameraAngle: 'high',
        continuity: 'cut',
        transitionNote: '开场黑屏切雨声先入，画面急推青石街孤灯',
        sourceChapterId: 1001,
        sourceParagraphs: [1],
        sourceQuote:
          '雨是子时下起来的。青石板上先是几点湿痕，而后连成一片，最后整条长街都浸在水声里。守夜人提着灯笼从巷口过，火光被雨丝割得支离破碎。',
        timelineEventId: 103,
        beatType: 'hook',
        tension: 4,
        characterBindings: [{ characterId: 7, groupId: 'grp-geng-draft' }],
        locationId: 3,
        locationGroupId: 'grp-loc-tower-rain',
        itemIds: [],
        visualAction:
          '子时暴雨倾盆，俯拍湿滑青石长街，老更夫提着摇晃暖黄灯笼从巷口走过，火光被密集雨丝切碎。',
        dialogue: '子时落雨，整座城都在等那一记更鼓。',
        speakerId: 1,
        voiceMode: 'vo',
        sfx: '暴雨拍打青石板、远方低沉风声、灯笼竹骨轻响',
        videoPrompt:
          'High angle wide shot slowly pushing in, midnight rainstorm over wet ancient Chinese bluestone street, elderly watchman walking past alley with flickering warm paper lantern sliced by rain streaks, moody slate blue and amber lighting, 9:16 vertical cinematic film',
        status: 'approved',
        takes: [
          {
            id: 'take-101-1',
            label: 'Take 1 · 冷雨俯拍',
            kind: 'keyframe',
            imageUrl: buildShotFrameSvg({
              code: 'S01 / 4s',
              title: '子时暴雨 · 巷口孤灯',
              shotMeta: '大远景 · 俯拍缓推 · VO 画外音',
              beat: '黄金钩子',
              palette: ['#0f172a', '#1e293b', '#38bdf8'],
              scene: 'rain_street',
            }),
            model: 'Seedream 3.0',
            seed: '8841203',
            note: '灯笼暖光与雨丝反差刚好，已选定入片',
            selected: true,
            createTime: '2026-08-12 13:10:00',
          },
          {
            id: 'take-101-2',
            label: 'Take 2 · 雾气偏浓',
            kind: 'keyframe',
            imageUrl: buildShotFrameSvg({
              code: 'S01 / T2',
              title: '子时暴雨 · 浓雾备选',
              shotMeta: '大远景 · 雾效加强',
              beat: '备选抽卡',
              palette: ['#111827', '#1f2937', '#818cf8'],
              scene: 'rain_street',
            }),
            model: 'Seedream 3.0',
            seed: '8841299',
            note: '雾偏厚看不清守夜人轮廓，留作备选',
            selected: false,
            createTime: '2026-08-12 13:14:00',
          },
        ],
        updateTime: '2026-08-12 13:20:00',
      },
      {
        id: 'shot-102',
        sortOrder: 2000,
        durationSec: 5,
        shotSize: 'medium',
        cameraMove: 'static',
        cameraAngle: 'eye',
        continuity: 'j_cut',
        transitionNote: '屋檐滴水声提前 0.5 秒进，切沈砚静立檐下',
        sourceChapterId: 1001,
        sourceParagraphs: [2],
        sourceQuote:
          '沈砚站在檐下，没有动。他已经在这里站了半个时辰，衣摆下沿滴着水，像是刚从河里捞上来。对面那扇门始终没开，可他知道里面有人——灯芯爆过三次，每次都在他数到七的时候。',
        timelineEventId: 103,
        beatType: 'setup',
        tension: 2,
        characterBindings: [{ characterId: 1, groupId: 'grp-shen-default' }],
        locationId: 3,
        locationGroupId: 'grp-loc-tower-rain',
        itemIds: [],
        visualAction:
          '沈砚一动不动立于木檐阴影中，靛青旧袍下摆不断滴水；前景微虚雨帘，对面窗纸透出忽明忽暗的烛火，灯芯轻微爆裂闪烁。',
        dialogue: '灯芯爆了三次，每次都在数到七的时候。',
        speakerId: 1,
        voiceMode: 'os',
        sfx: '檐下滴水声、远处纸窗内轻微灯芯噼啪声',
        videoPrompt:
          'Medium static eye-level shot, Chinese male detective standing motionless under dark wooden eaves in midnight rain, wet dark indigo constable robe dripping water, warm candle flicker behind opposite paper window in background, cinematic 35mm film grain, 9:16',
        status: 'keyframe_ready',
        takes: [
          {
            id: 'take-102-1',
            label: 'Take 1 · 檐下静立',
            kind: 'keyframe',
            imageUrl: buildShotFrameSvg({
              code: 'S02 / 5s',
              title: '檐下蹲守 · 三爆灯芯',
              shotMeta: '中景 · 固定平视 · OS 内心独白',
              beat: '铺垫',
              palette: ['#111827', '#1e293b', '#818cf8'],
              scene: 'eaves_wait',
            }),
            model: 'Kling 2.1',
            seed: '204911',
            note: '人物站姿与窗光层次稳定',
            selected: true,
            createTime: '2026-08-12 13:26:00',
          },
        ],
        updateTime: '2026-08-12 13:30:00',
      },
      {
        id: 'shot-103',
        sortOrder: 3000,
        durationSec: 4,
        shotSize: 'closeup',
        cameraMove: 'push_in',
        cameraAngle: 'low',
        continuity: 'carry_tail',
        transitionNote: '承接上一镜衣摆滴水，镜头下摇急推腰间断刀与按刀左手',
        sourceChapterId: 1001,
        sourceParagraphs: [3],
        sourceQuote:
          '"你要等的人不会来了。"身后的声音很轻，混在雨里几乎听不真切。沈砚没有回头，只是把手按在了腰间那截断刀上。刀是三年前断的，他一直没换。',
        timelineEventId: 101,
        beatType: 'conflict',
        tension: 4,
        characterBindings: [
          { characterId: 1, groupId: 'grp-shen-default' },
          { characterId: 2, groupId: 'grp-liu-default' },
        ],
        locationId: 3,
        locationGroupId: 'grp-loc-tower-rain',
        itemIds: [5],
        visualAction:
          '身后模糊绯色衣角一闪，沈砚并未回头，带着虎口旧疤的左手缓慢而稳重地按上腰间断刀木柄，雨水顺刀鞘滑落。',
        dialogue: '你要等的人不会来了。',
        speakerId: 2,
        voiceMode: 'vo',
        sfx: '雨声略收、手掌按紧麻布刀柄摩擦声、极轻脚步声',
        videoPrompt:
          'Low angle close-up pushing in on scarred male left hand gripping hemp-wrapped hilt of broken ancient sabre at waist, rain sliding down scabbard, blurred crimson silk figure stepping into shadows behind him, suspenseful noir lighting, 9:16',
        status: 'video_ready',
        takes: [
          {
            id: 'take-103-1',
            label: 'Take 1 · 按刀特写',
            kind: 'video',
            imageUrl: buildShotFrameSvg({
              code: 'S03 / 4s',
              title: '身后低语 · 手按断刀',
              shotMeta: '特写 · 仰拍推进 · 首尾帧接力',
              beat: '冲突升级',
              palette: ['#18181b', '#27272a', '#c084fc'],
              scene: 'blade_hand',
            }),
            model: 'Kling 2.1 Master',
            seed: '771024',
            note: '按刀动作干脆无多指，已出 4s 视频片段',
            selected: true,
            createTime: '2026-08-12 13:45:00',
          },
        ],
        updateTime: '2026-08-12 13:48:00',
      },
      {
        id: 'shot-104',
        sortOrder: 4000,
        durationSec: 5,
        shotSize: 'medium_close',
        cameraMove: 'static',
        cameraAngle: 'ots',
        continuity: 'shot_reverse',
        transitionNote: '过肩反打，保留冷峻侧颜对口型',
        sourceChapterId: 1001,
        sourceParagraphs: [4],
        sourceQuote: '"我知道。"他说，"我等的是他不来这件事本身。"',
        timelineEventId: 103,
        beatType: 'twist',
        tension: 4,
        characterBindings: [
          { characterId: 1, groupId: 'grp-shen-default' },
          { characterId: 2, groupId: 'grp-liu-default' },
        ],
        locationId: 3,
        locationGroupId: 'grp-loc-tower-rain',
        itemIds: [],
        visualAction:
          '过肩近景：前景虚化为柳三娘侧肩与银簪，焦点落在沈砚冷峻侧脸上，眼神沉静如铁，嘴唇轻启吐字。',
        dialogue: '我知道。我等的是他不来这件事本身。',
        speakerId: 1,
        voiceMode: 'lipsync',
        sfx: '冷雨背景音压低，突出人声低沉质感',
        videoPrompt:
          'Over-the-shoulder medium close-up, blurred crimson shoulder and silver hairpin in foreground, sharp focus on lean Chinese detective side profile speaking calmly in rainy night eaves, subtle breath mist, cinematic shallow depth of field, 9:16',
        status: 'keyframe_ready',
        takes: [
          {
            id: 'take-104-1',
            label: 'Take 1 · 过肩反打',
            kind: 'keyframe',
            imageUrl: buildShotFrameSvg({
              code: 'S04 / 5s',
              title: '冷峻反击 · 等他不来',
              shotMeta: '近景 · 过肩正反打 · 实拍对口型',
              beat: '反转',
              palette: ['#1e1b2e', '#2d1b2e', '#fb7185'],
              scene: 'dialogue_ots',
            }),
            model: 'Flux Kontext',
            seed: '339108',
            note: '双人构图轴线准确，适合做口型驱动',
            selected: true,
            createTime: '2026-08-12 13:55:00',
          },
        ],
        updateTime: '2026-08-12 14:00:00',
      },
      {
        id: 'shot-105',
        sortOrder: 5000,
        durationSec: 4,
        shotSize: 'full',
        cameraMove: 'pull_out',
        cameraAngle: 'low',
        continuity: 'cut',
        transitionNote: '雷雨骤急，仰拍鼓楼配合两记重鼓与骤然死寂',
        sourceChapterId: 1001,
        sourceParagraphs: [5],
        sourceQuote:
          '雨忽然大了。远处传来更鼓，一声，两声。第三声没有响——这在城里已经十七天没有发生过了。',
        timelineEventId: 103,
        beatType: 'climax',
        tension: 5,
        characterBindings: [],
        locationId: 3,
        locationGroupId: 'grp-loc-tower-rain',
        itemIds: [],
        visualAction:
          '暴雨骤然倾泻，仰拍七层暗木鼓楼耸入黑云；画面随两声沉重更鼓微微震颤，到第三拍时鼓声戛然而止，只剩刺耳雨幕。',
        dialogue: '第三声更鼓……又没响。',
        speakerId: 1,
        voiceMode: 'os',
        sfx: '沉重更鼓「咚——」「咚——」，随后第三拍彻底静音 1 秒，骤起雷雨',
        videoPrompt:
          'Dramatic low angle full shot pulling back from towering seven-story ancient Chinese wooden drum tower in torrential midnight rain, dark storm clouds swirling overhead, lone dim red lantern on top floor, eerie silence tension, 9:16 vertical cinema',
        status: 'draft',
        takes: [
          {
            id: 'take-105-1',
            label: 'Take 1 · 鼓楼缺更',
            kind: 'keyframe',
            imageUrl: buildShotFrameSvg({
              code: 'S05 / 4s',
              title: '暴雨骤急 · 鼓楼漏更',
              shotMeta: '全景 · 仰拍拉远 · 音效卡拍',
              beat: '高潮爆发',
              palette: ['#0f172a', '#1e293b', '#2dd4bf'],
              scene: 'drum_tower',
            }),
            model: 'Seedream 3.0',
            seed: '551902',
            note: '待生成 4s 视频并对齐更鼓音效节拍',
            selected: true,
            createTime: '2026-08-12 14:05:00',
          },
        ],
        updateTime: '2026-08-12 14:08:00',
      },
      {
        id: 'shot-106',
        sortOrder: 6000,
        durationSec: 4,
        shotSize: 'extreme_closeup',
        cameraMove: 'push_in',
        cameraAngle: 'eye',
        continuity: 'carry_tail',
        transitionNote: '急推瞳孔定格，黑屏出「第一集完 / 漏掉的时辰去了哪？」悬念字卡',
        sourceChapterId: 1001,
        sourceParagraphs: [5],
        sourceQuote: '沈砚终于转过身，雨水顺着他的下颌线往下淌，落进领口。',
        timelineEventId: 103,
        beatType: 'cliffhanger',
        tension: 5,
        characterBindings: [{ characterId: 1, groupId: 'grp-shen-default' }],
        locationId: 3,
        locationGroupId: 'grp-loc-tower-rain',
        itemIds: [],
        visualAction:
          '沈砚缓缓回身直视镜头，雨水顺冷峻下颌线淌入衣领，镜头急推至他锐利瞳孔，眸光映出远方鼓楼微火，瞬间黑屏切集尾悬念。',
        dialogue: '十七天前被吃掉的那个时辰，今夜该还债了。',
        speakerId: 1,
        voiceMode: 'lipsync',
        sfx: '低频重音「嗡——」心跳骤停声，瞬间静音',
        videoPrompt:
          'Extreme close-up pushing rapidly toward lean Chinese detective turning to face camera in heavy rain, water droplets streaming down sharp jawline into collar, intense eyes reflecting distant warm tower flame, dramatic cliffhanger ending, 9:16 vertical film',
        status: 'draft',
        takes: [
          {
            id: 'take-106-1',
            label: 'Take 1 · 回身眼神卡点',
            kind: 'keyframe',
            imageUrl: buildShotFrameSvg({
              code: 'S06 / 4s',
              title: '暴雨回眸 · 集尾悬念',
              shotMeta: '大特写 · 急推瞳孔 · 实拍对口型',
              beat: '集尾卡点',
              palette: ['#111827', '#312e81', '#f43f5e'],
              scene: 'cliffhanger_eye',
            }),
            model: 'Kling 2.1',
            seed: '991201',
            note: '集尾定格帧，留出片尾字幕安全区',
            selected: true,
            createTime: '2026-08-12 14:15:00',
          },
        ],
        updateTime: '2026-08-12 14:18:00',
      },
    ],
  },
  {
    id: 'ep-2',
    workId: 1,
    episodeNo: 2,
    title: '第 2 集 · 三年前的断刀',
    chapterIds: [1002],
    timelineEventIds: [101, 102],
    aspectRatio: '9:16',
    targetDurationSec: 45,
    hook: '雨夜闪回三年前霜降灭门案现场，火光中一刀齐口斩断佩刀的诡异瞬间。',
    climax: '沈砚发现断口处藏着极细刻痕，而当年匿名报官的人线索指向西市酒肆。',
    cliffhanger: '案卷上被朱笔涂抹的名字在烛火透照下隐约显形。',
    updateTime: '2026-08-13 11:30:00',
    shots: [
      {
        id: 'shot-201',
        sortOrder: 1000,
        durationSec: 4,
        shotSize: 'extreme_closeup',
        cameraMove: 'push_in',
        cameraAngle: 'low',
        continuity: 'cut',
        sourceChapterId: 1002,
        sourceParagraphs: [1],
        sourceQuote: '三年前霜降夜，刀身齐口而断，切面平整如镜。',
        timelineEventId: 101,
        beatType: 'hook',
        tension: 5,
        characterBindings: [{ characterId: 1, groupId: 'grp-shen-rain' }],
        locationId: 3,
        locationGroupId: 'grp-loc-tower-rain',
        itemIds: [5],
        visualAction: '火星飞溅慢镜头，长刀在黑影冷光下齐口崩断，半截残刃坠入雨泥。',
        dialogue: '这刀不是战损——是被人亲手截去一寸。',
        speakerId: 1,
        voiceMode: 'vo',
        sfx: '清脆金铁崩断声、慢动作低频轰鸣',
        status: 'keyframe_ready',
        takes: [
          {
            id: 'take-201-1',
            label: 'Take 1 · 断刃慢镜',
            kind: 'keyframe',
            imageUrl: buildShotFrameSvg({
              code: 'S01 / 4s',
              title: '霜降旧案 · 齐口断刀',
              shotMeta: '大特写 · 慢镜推近 · VO',
              beat: '黄金钩子',
              palette: ['#18181b', '#27272a', '#c084fc'],
              scene: 'blade_hand',
            }),
            model: 'Kling 2.1',
            selected: true,
            createTime: '2026-08-13 11:10:00',
          },
        ],
        updateTime: '2026-08-13 11:15:00',
      },
      {
        id: 'shot-202',
        sortOrder: 2000,
        durationSec: 5,
        shotSize: 'medium',
        cameraMove: 'follow',
        cameraAngle: 'eye',
        continuity: 'j_cut',
        sourceChapterId: 1002,
        sourceParagraphs: [2],
        timelineEventId: 102,
        beatType: 'cliffhanger',
        tension: 4,
        characterBindings: [
          { characterId: 1, groupId: 'grp-shen-default' },
          { characterId: 2, groupId: 'grp-liu-default' },
        ],
        locationId: null,
        itemIds: [5],
        visualAction: '西市酒肆暖灯下，柳三娘指尖停在断口细微刻痕处，笑意瞬间收敛。',
        dialogue: '这刻痕，你从哪儿见过的？',
        speakerId: 2,
        voiceMode: 'lipsync',
        sfx: '酒杯轻顿木桌、雨声渐远',
        status: 'draft',
        takes: [],
        updateTime: '2026-08-13 11:25:00',
      },
    ],
  },
  {
    id: 'ep-3',
    workId: 1,
    episodeNo: 3,
    title: '第 3 集 · 空屋余温与无名信',
    chapterIds: [1003],
    timelineEventIds: [104],
    aspectRatio: '9:16',
    targetDurationSec: 50,
    hook: '推开反锁旧宅木门，屋内空无一人，桌上半盏茶却还冒着热气。',
    climax: '窗台积灰现半只朝外脚印，无名信墨迹竟掺着鼓楼顶层尘土。',
    cliffhanger: '门外脚步声折返，烛火骤熄。',
    updateTime: '2026-08-14 09:40:00',
    shots: [],
  },
]
