/**
 * API が拒んだ理由。RFC 9457 の Problem Details を、API の境界(src/api/client.ts)で一度だけこの形にする。
 * code はバックエンドの ErrorCode(分岐に使う)、detail は人の読む説明。code のない応答(プロキシの失敗など)は null。
 */
export type Problem = { status: number; code: string | null; detail: string }

/** API の呼び出しが失敗したときに投げる。画面は problem だけを見る。 */
export class ApiProblem extends Error {
  readonly problem: Problem

  constructor(problem: Problem) {
    super(problem.detail)
    this.name = 'ApiProblem'
    this.problem = problem
  }
}

/** バックエンドに届かなかったとき(fetch 自体の失敗)。 */
export const UNREACHABLE: Problem = {
  status: 0,
  code: null,
  detail: 'バックエンドに接続できない。mise run dev:backend で起動しているか確かめる。',
}

function fallbackDetail(status: number): string {
  if (status === 502 || status === 503 || status === 504) {
    return `バックエンドが応答しない(${status})。mise run dev:backend で起動しているか確かめる。`
  }
  if (status === 404) return '対象が見つからない(404)'
  return `要求が失敗した(${status})`
}

/** 失敗した応答の状態コードと本文(JSON として読めたもの、読めなければ undefined)から Problem を作る。 */
export function parseProblem(status: number, body: unknown): Problem {
  const fields = typeof body === 'object' && body !== null ? (body as Record<string, unknown>) : {}
  const code = typeof fields.code === 'string' && fields.code !== '' ? fields.code : null
  const detail =
    typeof fields.detail === 'string' && fields.detail !== ''
      ? fields.detail
      : typeof fields.title === 'string' && fields.title !== ''
        ? fields.title
        : fallbackDetail(status)
  return { status, code, detail }
}
