import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { useState, type FormEvent } from 'react'
import { api, type OrganizationView } from '../../api/client'
import { writeDeal } from '../../api/queries'
import { ActionButton } from '../Action'
import { Rejection } from '../Rejection'

/** 融資案件を作る。借り手は借り手の組織から、リード銀行は金融機関から選ぶ。作ったら融資案件のページへ移る。 */
export function CreateDealForm({ organizations }: { organizations: OrganizationView[] }) {
  const borrowers = organizations.filter((o) => o.kind === 'BORROWER')
  const banks = organizations.filter((o) => o.kind === 'FINANCIAL_INSTITUTION')
  const [borrower, setBorrower] = useState('')
  const [lead, setLead] = useState('')
  const [purpose, setPurpose] = useState('')
  const [currency, setCurrency] = useState('JPY')
  const client = useQueryClient()
  const navigate = useNavigate()
  const create = useMutation({
    mutationFn: api.createDeal,
    onSuccess: (deal) => {
      writeDeal(client, deal)
      void navigate({ to: '/deals/$dealId', params: { dealId: deal.id } })
    },
  })

  const borrowerId = borrower === '' ? borrowers[0]?.id : Number(borrower)
  const leadId = lead === '' ? banks[0]?.id : Number(lead)
  const reason =
    borrowerId === undefined
      ? '借り手の組織を先に登録する'
      : leadId === undefined
        ? '金融機関の組織を先に登録する'
        : purpose.trim() === ''
          ? '目的を入れる'
          : !/^[A-Z]{3}$/.test(currency)
            ? '通貨は英大文字 3 字(JPY など)'
            : null

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (reason !== null || borrowerId === undefined || leadId === undefined) return
    create.mutate({ borrowerOrganizationId: borrowerId, leadOrganizationId: leadId, purpose: purpose.trim(), currency })
  }

  return (
    <form className="form" onSubmit={submit} aria-label="融資案件を作る">
      <div className="fields">
        <label className="field">
          借り手
          <select value={borrowerId ?? ''} onChange={(e) => setBorrower(e.target.value)} disabled={borrowers.length === 0}>
            {borrowers.map((o) => (
              <option key={o.id} value={o.id}>
                {o.name}
              </option>
            ))}
          </select>
        </label>
        <label className="field">
          リード銀行
          <select value={leadId ?? ''} onChange={(e) => setLead(e.target.value)} disabled={banks.length === 0}>
            {banks.map((o) => (
              <option key={o.id} value={o.id}>
                {o.name}
              </option>
            ))}
          </select>
        </label>
        <label className="field">
          通貨
          <input value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase())} size={4} maxLength={3} />
        </label>
      </div>
      <label className="field">
        目的
        <input value={purpose} onChange={(e) => setPurpose(e.target.value)} placeholder="例: 新工場の設備資金" maxLength={2000} />
      </label>
      <div className="row">
        <ActionButton type="submit" variant="primary" label="作る" pending={create.isPending} disabledReason={reason} />
      </div>
      <Rejection error={create.error} />
    </form>
  )
}
