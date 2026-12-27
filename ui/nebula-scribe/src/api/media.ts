import request from '../utils/request'

export interface ScribeMediaUploadResult {
  url: string
  objectKey?: string
  mediaKind: 'image' | 'video'
  category: string
  contentType: string
  fileName: string
  sizeBytes: number
  width?: number
  height?: number
  storage: 'minio' | 'inline_data_uri'
}

/**
 * 上传本地图片或视频至写作台媒体服务（生产环境直传 MinIO 公开桶并返回永久直链）。
 */
export async function uploadScribeMedia(
  file: File,
  opts: { workId?: string; category?: 'storyboard' | 'video' | 'casting' | 'cover' } = {},
): Promise<ScribeMediaUploadResult> {
  const form = new FormData()
  form.append('file', file)
  if (opts.workId) {
    form.append('workId', opts.workId)
  }
  if (opts.category) {
    form.append('category', opts.category)
  }
  const { data } = await request.post<{ code: number; data: ScribeMediaUploadResult }>(
    '/scribe/media/upload',
    form,
    {
      timeout: 300_000,
      headers: {
        // 交由浏览器自动生成 multipart/form-data boundary
        'Content-Type': undefined as unknown as string,
      },
    },
  )
  return data.data
}
