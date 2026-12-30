import axios from 'axios'

export interface ApiEnvelope<T> {
  code: number
  msg?: string
  message?: string
  data: T
}

export const http = axios.create({
  baseURL: '/api/commerce',
  timeout: 30000,
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('nebula_token') || localStorage.getItem('Authorization')
  if (token) {
    config.headers.Authorization = token
  }
  return config
})

export async function unwrap<T>(promise: Promise<{ data: ApiEnvelope<T> }>): Promise<T> {
  const { data } = await promise
  if (data && typeof data.code === 'number' && data.code !== 200 && data.code !== 0) {
    throw new Error(data.msg || data.message || `请求失败 (${data.code})`)
  }
  return data.data
}
