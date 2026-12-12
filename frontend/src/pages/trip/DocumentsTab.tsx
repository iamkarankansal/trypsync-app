import { useRef, useState, type DragEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { documentsApi } from '../../api/endpoints'
import type { DocumentResponse } from '../../api/types'
import { dateTime, fileSize } from '../../lib/format'
import { ConfirmButton, Empty, ErrorBox, Spinner, errorMessage } from '../../components/ui'
import { useTrip } from './TripContext'

const MAX_BYTES = 10 * 1024 * 1024 // matches app.document.max-size-bytes default

const fileIcon = (ct: string) =>
  ct.startsWith('image/') ? '🖼️' : ct === 'application/pdf' ? '📄' : ct.includes('sheet') || ct.includes('excel') ? '📊' : ct.includes('word') ? '📝' : '📎'

export default function DocumentsTab() {
  const { trip, me, isOwner, memberName } = useTrip()
  const qc = useQueryClient()
  const input = useRef<HTMLInputElement>(null)
  const [uploading, setUploading] = useState<string[]>([])
  const [error, setError] = useState<unknown>(null)
  const [drag, setDrag] = useState(false)
  const q = useQuery({ queryKey: ['documents', trip.id], queryFn: () => documentsApi.list(trip.id) })
  const refresh = () => qc.invalidateQueries({ queryKey: ['documents', trip.id] })

  async function upload(files: FileList | File[]) {
    setError(null)
    const arr = Array.from(files)
    const tooBig = arr.filter((f) => f.size > MAX_BYTES)
    if (tooBig.length) setError(new Error(`${tooBig.map((f) => f.name).join(', ')}: files must be 10 MB or smaller.`))
    const ok = arr.filter((f) => f.size <= MAX_BYTES)
    setUploading(ok.map((f) => f.name))
    for (const f of ok) {
      try {
        await documentsApi.upload(trip.id, f)
      } catch (e) {
        setError(new Error(`${f.name}: ${errorMessage(e)}`))
      }
      setUploading((u) => u.filter((n) => n !== f.name))
    }
    await refresh()
  }

  function onDrop(e: DragEvent) {
    e.preventDefault()
    setDrag(false)
    if (e.dataTransfer.files.length) upload(e.dataTransfer.files)
  }

  async function run(fn: () => Promise<unknown>) {
    setError(null)
    try {
      await fn()
    } catch (e) {
      setError(e)
    }
  }

  const docs = [...(q.data ?? [])].sort((a, b) => b.createdAt.localeCompare(a.createdAt))
  const canDelete = (d: DocumentResponse) => isOwner || d.uploadedById === me?.userId

  return (
    <div className="stack-lg">
      <div
        className={`dropzone ${drag ? 'drag' : ''}`}
        onDragOver={(e) => {
          e.preventDefault()
          setDrag(true)
        }}
        onDragLeave={() => setDrag(false)}
        onDrop={onDrop}
        onClick={() => input.current?.click()}
        role="button"
        tabIndex={0}
        onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && input.current?.click()}
      >
        <div className="big-emoji">📤</div>
        <div className="strong">Drop tickets, bookings or IDs here</div>
        <div className="muted small">or click to choose files · up to 10 MB each</div>
        <input
          ref={input}
          type="file"
          multiple
          hidden
          onChange={(e) => {
            if (e.target.files?.length) upload(e.target.files)
            e.target.value = ''
          }}
        />
      </div>
      {uploading.length > 0 && <Spinner label={`Uploading ${uploading.join(', ')}…`} />}
      <ErrorBox error={error} />

      {q.isLoading ? (
        <Spinner />
      ) : q.error ? (
        <ErrorBox error={q.error} onRetry={() => q.refetch()} />
      ) : docs.length === 0 ? (
        <Empty icon="🗂️" title="No documents yet" />
      ) : (
        <ul className="card list">
          {docs.map((d) => (
            <li key={d.id} className="list-row">
              <span className="cat-icon">{fileIcon(d.contentType)}</span>
              <div className="grow">
                <div className="strong break">{d.originalFileName}</div>
                <div className="muted small">
                  {fileSize(d.fileSize)} · {d.uploadedById === me?.userId ? 'you' : memberName(d.uploadedById)} · {dateTime(d.createdAt)}
                </div>
              </div>
              <div className="actions">
                <button className="btn btn-sm btn-ghost" onClick={() => run(() => documentsApi.download(trip.id, d))}>
                  Download
                </button>
                {canDelete(d) && (
                  <ConfirmButton message={`Delete ${d.originalFileName}?`} onConfirm={() => run(async () => { await documentsApi.remove(trip.id, d.id); await refresh() })}>
                    ✕
                  </ConfirmButton>
                )}
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
