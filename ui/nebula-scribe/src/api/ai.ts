import { get, post } from '../utils/request'
import { delay, useMockFor } from './mock'
import type {
  AiGenerateRequest,
  AiGenerateResult,
  ImageGenerateRequest,
  ImageGenerateResult,
  ImageGenerateStatus,
} from '../types/ai'

/**
 * AI 写作辅助接口。
 *
 * 后端由 nebula-sdk-ai 的流程编排承接，前端只传意图与上下文。
 */
const BASE = '/scribe/ai'

const MOCK_TEXT: Record<string, string> = {
  continue:
    '他推开门。屋里没有人，桌上的茶还温着，杯沿留着一道极浅的口脂痕。窗是从里面闩上的，可窗台的灰上印着半只脚印——朝外。\n\n沈砚在桌边坐下，把断刀横放在膝上。雨声忽然停了，静得能听见自己的心跳。他数到七，灯芯"啪"地爆了一下。',
  polish:
    '雨自子时落下。青石板先洇出几点湿痕，继而连成一片，最后整条长街都浸在水声里。守夜人提灯过巷，火光被雨丝割得零碎。',
  expand:
    '雨是子时下起来的。起初只是几点，落在青石板上洇开铜钱大的湿痕，一点，两点，彼此还够不着。约莫一炷香后，湿痕连成了片，再分不出哪一滴是哪一滴。到最后，整条长街都浸在水声里——不是雷雨那种劈头盖脸的响，是细密而耐心的、仿佛要下到天亮的声音。守夜人提着灯笼从巷口过，油纸罩子被雨水打得发亮，火光透出来，被雨丝割得支离破碎，在墙上晃出一片碎金。',
  condense: '子时落雨，长街尽湿。守夜人提灯过巷，火光被雨割碎。',
  rewrite:
    '若从守夜人的眼里看：他提灯拐进长街时，雨才刚起。檐下站着个人，一动不动，像块被雨浇透的石头。他绕开走了，没敢多看——这半个月里，这条街上多的是不该多看的东西。',
  brainstorm: '',
  outline: '',
  critique:
    '三处需要留意：\n\n1. 第三章交代「灯芯爆过三次」，但第一章设定的更漏规则是「七」，两个数字的象征系统尚未打通，读者会误以为三也有含义。\n\n2. 柳三娘在第二章说自己「那晚不在城里」，与设定库中「她是当年报官的人」冲突——需要明确这是她的谎言，并在文中留下可被察觉的破绽。\n\n3. 断刀的刻痕是第三卷的关键，但前两卷从未有人近距离看过这把刀，缺少铺垫。建议在第四章让更夫瞥见一眼并露出异色。',
}

const MOCK_OPTIONS: Record<string, string[]> = {
  brainstorm: [
    '屋里的人其实一直都在，只是沈砚看不见他——漏更司的成员会被「遗忘」，包括从视野里消失。',
    '桌上的信是沈砚三年前自己写的，他忘了这件事，而这正是他被漏掉的那个时辰。',
    '柳三娘先一步到过这里，她带走了本该留下的第二封信。',
    '更夫今晚没有漏敲，是沈砚自己漏听了——异象第一次落到主角身上。',
  ],
  outline: [
    '第五章 · 守鼓楼：沈砚夜宿鼓楼顶层，记录每一记更鼓，亲历漏敲的瞬间。',
    '第六章 · 少了的那个时辰：醒来后发现自己丢失了子时到丑时的记忆，桌上多了一封自己笔迹的信。',
    '第七章 · 三娘的破绽：对质柳三娘，她的说辞与信中细节对不上，沈砚第一次怀疑她。',
    '第八章 · 袖口的墨：更夫死于家中，袖口墨迹与信墨同源，漏更司浮出水面。',
  ],
}

/** 触发一次 AI 生成。 */
export const generate = async (body: AiGenerateRequest): Promise<AiGenerateResult> => {
  if (useMockFor('ai')) {
    return delay(
      {
        id: `mock-${Date.now()}`,
        action: body.action,
        content: MOCK_TEXT[body.action] ?? '（模型未返回内容）',
        options: MOCK_OPTIONS[body.action] ?? null,
        tokensUsed: 320,
        createTime: new Date().toISOString(),
      },
      900,
    )
  }

  return post<AiGenerateResult>(`${BASE}/generate`, body)
}

/** 全书一致性检查（长任务，后端异步执行）。 */
export const checkConsistency = async (workId: number | string): Promise<AiGenerateResult> => {
  if (useMockFor('ai')) {
    return delay(
      {
        id: `mock-check-${Date.now()}`,
        action: 'critique',
        content: MOCK_TEXT.critique!,
        options: null,
        tokensUsed: 1_280,
        createTime: new Date().toISOString(),
      },
      1_400,
    )
  }

  return post<AiGenerateResult>(`${BASE}/works/${workId}/consistency-check`)
}

const buildMockPlaceholderSvg = (prompt: string, ratio: string): string => {
  const [w, h] = ratio === '16:9' ? [1280, 720] : ratio === '1:1' ? [1024, 1024] : [720, 1280]
  const digest = prompt.slice(0, 28).replace(/[<>&"]/g, '')
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="0 0 ${w} ${h}">
    <defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#312e81"/><stop offset="100%" stop-color="#0f766e"/></linearGradient></defs>
    <rect width="100%" height="100%" fill="url(#g)"/>
    <text x="50%" y="48%" fill="#ffffff" font-family="sans-serif" font-size="34" text-anchor="middle">AI Mock 预览 (${ratio})</text>
    <text x="50%" y="54%" fill="#e2e8f0" font-family="sans-serif" font-size="22" text-anchor="middle">${digest}</text>
  </svg>`
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`
}

/** 查询站内 AI 生图服务就绪状态。 */
export const fetchImageGenStatus = async (): Promise<ImageGenerateStatus> => {
  if (useMockFor('ai')) {
    return {
      available: true,
      provider: 'mock',
      defaultSize: '1024x1792',
      supportsReferenceEdit: true,
    }
  }
  return get<ImageGenerateStatus>(`${BASE}/images/status`)
}

/** 调用站内 AI 生图（Rova 等 OpenAI 兼容生图接口，自动配置 240s 长超时）。 */
export const generateImage = async (body: ImageGenerateRequest): Promise<ImageGenerateResult> => {
  if (useMockFor('ai')) {
    const ratio = body.aspectRatio || '9:16'
    return delay(
      {
        url: buildMockPlaceholderSvg(body.prompt, ratio),
        mimeType: 'image/svg+xml',
        width: ratio === '16:9' ? 1280 : ratio === '1:1' ? 1024 : 720,
        height: ratio === '16:9' ? 720 : ratio === '1:1' ? 1024 : 1280,
        size: body.size || '1024x1792',
        mode: body.referenceImages?.length ? 'i2i' : 't2i',
        provider: 'mock',
        model: 'mock-image',
        costMs: 900,
        createTime: new Date().toISOString(),
      },
      900,
    )
  }

  return post<ImageGenerateResult>(`${BASE}/images/generate`, body, {
    timeout: 240_000,
  })
}
