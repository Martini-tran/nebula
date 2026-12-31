import { EventEmitter } from 'node:events'
import crypto from 'node:crypto'
import type { DesktopJob, DesktopJobLog, TaskLane } from '../../shared/types'

export interface TaskContext {
  jobId: string
  log: (message: string, level?: 'info' | 'warn' | 'error') => void
  setProgress: (progress: number) => void
}

interface InternalTask {
  job: DesktopJob
  executor: (ctx: TaskContext) => Promise<{ outputPath?: string } | void>
}

/**
 * 双通道本地任务调度器：
 * - gpu 通道默认并发 = 1（避免 ComfyUI 推理与 ffmpeg NVENC 同时抢显存导致 OOM）
 * - io  通道默认并发 = 2（文件拷贝、MinIO 同步、轻量脚本）
 */
export class DualLaneTaskQueue extends EventEmitter {
  private readonly laneConcurrency: Record<TaskLane, number>
  private readonly runningCount: Record<TaskLane, number> = { gpu: 0, io: 0 }
  private readonly queues: Record<TaskLane, InternalTask[]> = { gpu: [], io: [] }
  private readonly jobs = new Map<string, DesktopJob>()

  constructor(gpuConcurrency = 1, ioConcurrency = 2) {
    super()
    this.laneConcurrency = { gpu: gpuConcurrency, io: ioConcurrency }
  }

  enqueue(
    name: string,
    lane: TaskLane,
    executor: (ctx: TaskContext) => Promise<{ outputPath?: string } | void>,
    meta?: { remoteJobId?: string },
  ): DesktopJob {
    const job: DesktopJob = {
      id: crypto.randomUUID(),
      name,
      lane,
      status: 'queued',
      progress: 0,
      createdAt: new Date().toISOString(),
      remoteJobId: meta?.remoteJobId,
    }
    this.jobs.set(job.id, job)
    this.queues[lane].push({ job, executor })
    this.emitUpdate(job)
    this.drain(lane)
    return { ...job }
  }

  listJobs(): DesktopJob[] {
    return Array.from(this.jobs.values())
      .map((j) => ({ ...j }))
      .sort((a, b) => (a.createdAt < b.createdAt ? 1 : -1))
  }

  private drain(lane: TaskLane): void {
    while (this.runningCount[lane] < this.laneConcurrency[lane] && this.queues[lane].length > 0) {
      const next = this.queues[lane].shift()!
      this.runTask(next)
    }
  }

  private async runTask(task: InternalTask): Promise<void> {
    const { job, executor } = task
    this.runningCount[job.lane] += 1
    job.status = 'running'
    job.startedAt = new Date().toISOString()
    this.emitUpdate(job)

    const ctx: TaskContext = {
      jobId: job.id,
      log: (message, level = 'info') => {
        const entry: DesktopJobLog = {
          jobId: job.id,
          timestamp: new Date().toISOString(),
          level,
          message,
        }
        this.emit('log', entry)
      },
      setProgress: (progress) => {
        job.progress = Math.max(0, Math.min(100, Math.round(progress)))
        this.emitUpdate(job)
      },
    }

    try {
      ctx.log(`任务开始执行 [${job.lane.toUpperCase()} 通道]: ${job.name}`)
      const result = await executor(ctx)
      job.status = 'completed'
      job.progress = 100
      if (result && result.outputPath) {
        job.outputPath = result.outputPath
      }
      job.finishedAt = new Date().toISOString()
      ctx.log(`任务完成: ${job.name}`)
    } catch (err: unknown) {
      job.status = 'failed'
      job.error = err instanceof Error ? err.message : String(err)
      job.finishedAt = new Date().toISOString()
      ctx.log(`任务失败: ${job.error}`, 'error')
    } finally {
      this.runningCount[job.lane] -= 1
      this.emitUpdate(job)
      this.drain(job.lane)
    }
  }

  private emitUpdate(job: DesktopJob): void {
    this.emit('update', { ...job })
  }
}
