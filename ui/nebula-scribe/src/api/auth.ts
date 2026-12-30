import { post } from '../utils/request'
import { MOCK_TOKEN, delay, useMockFor } from './mock'
import type {
  CaptchaCheckResult,
  CaptchaGetResult,
  CaptchaType,
  LoginRequest,
  LoginResult,
  RegisterRequest,
  RegisterResult,
  TrustedLoginRequest,
} from '../types/auth'

/**
 * 登录与验证码接口。
 *
 * 真实模式下直接调用 manager 现有端点（均在网关白名单内）；
 * 开启前端「无后端 Mock」开关后，允许免后端直接进入本地体验态。
 */
const BASE = '/manager'

export const buildMockLoginResult = (username = 'demo', trustDevice = true): LoginResult => ({
  tokenName: 'Authorization',
  tokenValue: MOCK_TOKEN,
  userId: 1,
  username,
  nickname: username === 'demo' ? '本地作者' : username,
  trustedDeviceToken: trustDevice ? 'td_mock_trusted_device' : null,
  trustedDeviceExpiresAt: trustDevice ? Date.now() + 30 * 24 * 3600 * 1000 : null,
  tokenTimeoutSeconds: trustDevice ? 30 * 24 * 3600 : 24 * 3600,
})

/** 获取滑块验证码图片。 */
export const fetchCaptcha = (captchaType: CaptchaType, clientUid: string) =>
  post<CaptchaGetResult>(`${BASE}/captcha/get`, { captchaType, clientUid })

/** 校验滑块位置，通过后返回一次性 verifyToken。 */
export const checkCaptcha = (captchaType: CaptchaType, token: string, pointJson: string) =>
  post<CaptchaCheckResult>(`${BASE}/captcha/check`, { captchaType, token, pointJson })

/** 用户名密码登录（常规登录免验证码，仅连续失败触发风控时需传 captchaVerifyToken）。 */
export const login = (body: LoginRequest) => {
  if (useMockFor('auth')) {
    return delay(buildMockLoginResult(body.username || 'demo', Boolean(body.trustDevice)), 180)
  }
  return post<LoginResult>(`${BASE}/auth/login`, body)
}

/** 自助注册新账号（服务端强制校验滑块并自动分配 scribe 创作者角色）。 */
export const register = (body: RegisterRequest) => {
  if (useMockFor('auth')) {
    return delay(
      {
        userId: 1001,
        username: body.username || 'demo',
        nickname: body.nickname || body.username || '新作者',
      } as RegisterResult,
      180,
    )
  }
  return post<RegisterResult>(`${BASE}/auth/register`, body)
}

/** 受信任设备无感自动续登。 */
export const trustedLogin = (body: TrustedLoginRequest) => {
  if (useMockFor('auth')) {
    return delay(buildMockLoginResult('demo', true), 120)
  }
  return post<LoginResult>(`${BASE}/auth/trusted-login`, body)
}

/** 退出登录（携带信任凭证时一并吊销当前设备的信任状态）。 */
export const logout = (body?: Partial<TrustedLoginRequest>) => {
  if (useMockFor('auth')) {
    return delay(undefined, 80)
  }
  return post<void>(`${BASE}/auth/logout`, body)
}
