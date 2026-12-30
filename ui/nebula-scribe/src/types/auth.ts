/**
 * 账号相关类型：scribe 不自建账号，复用 manager 的 sys_user 登录体系。
 * 字段与后端 LoginRequest / LoginResponse / TrustedLoginRequest / 验证码接口一一对应。
 */

/** 验证码类型，目前只接滑块拼图。 */
export type CaptchaType = 'blockPuzzle'

/** 登录入参（常规登录免传验证码；仅触发风控时携带 captchaType 与 captchaVerifyToken）。 */
export interface LoginRequest {
  username: string
  password: string
  captchaType?: CaptchaType
  /** 滑块校验通过后拿到的一次性令牌（按需传入） */
  captchaVerifyToken?: string
  /** 是否信任当前设备（勾选后签发 30 天免重复登录会话与设备信任凭证） */
  trustDevice?: boolean
  /** 客户端设备唯一标识 */
  deviceId?: string
  /** 已保存的设备信任凭证（用于免风控校验） */
  trustedDeviceToken?: string
}

/** 自助注册入参（强制滑块验证，服务端自动分配 scribe 普通创作者角色）。 */
export interface RegisterRequest {
  username: string
  password: string
  nickname?: string
  captchaType: CaptchaType
  captchaVerifyToken: string
}

/** 自助注册返回。 */
export interface RegisterResult {
  userId: number | string
  username: string
  nickname?: string | null
}

/** 受信任设备自动续登 / 登出吊销入参。 */
export interface TrustedLoginRequest {
  deviceId: string
  trustedDeviceToken: string
}

/** 登录返回。 */
export interface LoginResult {
  userId: number | string
  username: string
  nickname?: string | null
  tokenName: string
  tokenValue: string
  /** 勾选信任设备时下发的 30 天设备信任凭证 */
  trustedDeviceToken?: string | null
  /** 设备信任凭证到期时间戳（毫秒） */
  trustedDeviceExpiresAt?: number | null
  /** 本次会话有效期（秒） */
  tokenTimeoutSeconds?: number | null
}

/** 当前登录用户（落本地存储）。 */
export interface AuthUser {
  userId: number | string
  username: string
  nickname?: string | null
}

/** /captcha/get 返回（透传 aj-captcha 结构）。 */
export interface CaptchaGetResult {
  repCode: string
  repMsg?: string | null
  repData?: {
    originalImageBase64?: string
    jigsawImageBase64?: string
    /** AES 密钥，服务端开启加密时存在，用于加密坐标 */
    secretKey?: string
    token?: string
  } | null
}

/** /captcha/check 返回。 */
export interface CaptchaCheckResult {
  captchaType: CaptchaType
  verifyToken: string
  expiresInSeconds: number
}
