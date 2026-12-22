import { post } from '../utils/request'
import { MOCK_TOKEN, delay, useMockFor } from './mock'
import type {
  CaptchaCheckResult,
  CaptchaGetResult,
  CaptchaType,
  LoginRequest,
  LoginResult,
} from '../types/auth'

/**
 * 登录与验证码接口。
 *
 * 真实模式下直接调用 manager 现有端点（均在网关白名单内）；
 * 开启前端「无后端 Mock」开关后，允许免后端直接进入本地体验态。
 */
const BASE = '/manager'

export const buildMockLoginResult = (username = 'demo'): LoginResult => ({
  tokenName: 'Authorization',
  tokenValue: MOCK_TOKEN,
  userId: 1,
  username,
  nickname: username === 'demo' ? '本地作者' : username,
})

/** 获取滑块验证码图片。 */
export const fetchCaptcha = (captchaType: CaptchaType, clientUid: string) =>
  post<CaptchaGetResult>(`${BASE}/captcha/get`, { captchaType, clientUid })

/** 校验滑块位置，通过后返回一次性 verifyToken。 */
export const checkCaptcha = (captchaType: CaptchaType, token: string, pointJson: string) =>
  post<CaptchaCheckResult>(`${BASE}/captcha/check`, { captchaType, token, pointJson })

/** 用户名密码登录。 */
export const login = (body: LoginRequest) => {
  if (useMockFor('auth')) {
    return delay(buildMockLoginResult(body.username || 'demo'), 180)
  }
  return post<LoginResult>(`${BASE}/auth/login`, body)
}

/** 退出登录。 */
export const logout = () => {
  if (useMockFor('auth')) {
    return delay(undefined, 80)
  }
  return post<void>(`${BASE}/auth/logout`)
}
