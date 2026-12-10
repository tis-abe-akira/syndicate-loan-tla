import { useState, type FormEvent } from 'react'
import type { OrganizationKind, OrganizationView } from '../../api/client'
import { useRegisterOrganization } from '../../api/queries'
import { ORGANIZATION_KIND } from '../../lib/labels'
import { ActionButton } from '../Action'
import { Rejection } from '../Rejection'

/** 組織の一覧と登録。融資案件の借り手・リード銀行・出資者は、ここの組織から選ぶ。 */
export function Organizations({ organizations }: { organizations: OrganizationView[] }) {
  const [name, setName] = useState('')
  const [kind, setKind] = useState<OrganizationKind>('FINANCIAL_INSTITUTION')
  const register = useRegisterOrganization()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (name.trim() === '') return
    register.mutate({ name: name.trim(), kind }, { onSuccess: () => setName('') })
  }

  return (
    <div className="stack">
      {organizations.length === 0 ? (
        <p className="empty">組織はまだない。</p>
      ) : (
        <table className="ledger">
          <thead>
            <tr>
              <th>#</th>
              <th>名前</th>
              <th>種類</th>
            </tr>
          </thead>
          <tbody>
            {organizations.map((o) => (
              <tr key={o.id}>
                <td className="num">{o.id}</td>
                <td>{o.name}</td>
                <td>{ORGANIZATION_KIND[o.kind]}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <form className="form" onSubmit={submit} aria-label="組織を登録する">
        <div className="fields">
          <label className="field">
            名前
            <input value={name} onChange={(e) => setName(e.target.value)} maxLength={200} />
          </label>
          <label className="field">
            種類
            <select value={kind} onChange={(e) => setKind(e.target.value as OrganizationKind)}>
              {(Object.keys(ORGANIZATION_KIND) as OrganizationKind[]).map((k) => (
                <option key={k} value={k}>
                  {ORGANIZATION_KIND[k]}
                </option>
              ))}
            </select>
          </label>
          <ActionButton
            type="submit"
            label="登録する"
            pending={register.isPending}
            disabledReason={name.trim() === '' ? '名前を入れる' : null}
          />
        </div>
        <Rejection error={register.error} />
      </form>
    </div>
  )
}
