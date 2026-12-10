import { describe, expect, it } from 'vitest'
import { dealStrip } from './labels'

describe('dealStrip', () => {
  it('組成中なら、準備中は済み、組成中が今、組成済みはまだ', () => {
    const { path, terminals } = dealStrip('FORMING')
    expect(path.map((s) => s.state)).toEqual(['done', 'current', 'todo'])
    expect(terminals.map((s) => s.state)).toEqual(['todo', 'todo'])
  })

  it('組成済みなら、主な道の終わりが今', () => {
    expect(dealStrip('FORMED').path.map((s) => s.state)).toEqual(['done', 'done', 'current'])
  })

  it('謝絶なら、主な道は通らなかったことにし、謝絶だけが今', () => {
    const { path, terminals } = dealStrip('DECLINED')
    expect(path.map((s) => s.state)).toEqual(['skipped', 'skipped', 'skipped'])
    expect(terminals).toEqual([
      { status: 'WITHDRAWN', state: 'todo' },
      { status: 'DECLINED', state: 'current' },
    ])
  })
})
