import { describe, expect, it } from 'vitest'
import { parseProblem } from './problem'

describe('parseProblem', () => {
  it('バックエンドの Problem Details から状態・コード・説明を取る', () => {
    const body = {
      type: 'urn:syndicate-loan:problem:earlier-row-unpaid',
      title: 'EARLIER_ROW_UNPAID',
      status: 409,
      detail: '同じドローダウンの、返済日の古い行から順に記録する',
      instance: '/api/facilities/7/schedule-items/12/repayment',
      code: 'EARLIER_ROW_UNPAID',
    }
    expect(parseProblem(409, body)).toEqual({
      status: 409,
      code: 'EARLIER_ROW_UNPAID',
      detail: '同じドローダウンの、返済日の古い行から順に記録する',
    })
  })

  it('code のない Problem Details は code を null にし、detail がなければ title を説明にする', () => {
    expect(parseProblem(404, { title: 'Not Found', status: 404 })).toEqual({ status: 404, code: null, detail: 'Not Found' })
  })

  it('JSON でない応答(プロキシの失敗など)は、状態コードから説明を作る', () => {
    expect(parseProblem(502, undefined)).toEqual({
      status: 502,
      code: null,
      detail: 'バックエンドが応答しない(502)。mise run dev:backend で起動しているか確かめる。',
    })
    expect(parseProblem(500, 'Internal Server Error')).toEqual({ status: 500, code: null, detail: '要求が失敗した(500)' })
  })

  it('型の違う項目は使わない', () => {
    expect(parseProblem(409, { code: 42, detail: ['x'] })).toEqual({ status: 409, code: null, detail: '要求が失敗した(409)' })
  })
})
