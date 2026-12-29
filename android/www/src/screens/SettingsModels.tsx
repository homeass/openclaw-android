import { useState, useEffect } from 'react'
import { useRoute } from '../lib/router'
import { bridge } from '../lib/bridge'
import { t } from '../i18n'

// Curated OpenCode Zen models, kept in step with BridgeGuard.opencodeModels (a unit test compares
// them). The Zen catalog is dynamic, so the screen also offers a custom model id. The Go provider
// uses the same catalog under its own prefix.
const ZEN_MODELS = [
  'opencode/gpt-5.6-sol',
  'opencode/gpt-6.1-sol',
  'opencode/kimi-k3',
  'opencode/deepseek-v4-flash',
  'opencode/claude-opus-4-5',
  'opencode/claude-opus-5',
  'opencode/glm-5.3',
  'opencode/gemini-3.8-flash',
  'opencode/qwen3.8-max',
]
const GO_MODELS = ZEN_MODELS.map((m) => m.replace(/^opencode\//, 'opencode-go/'))

const CUSTOM = '__custom__'
const ZEN = 'opencode'
const GO = 'opencode-go'

interface ModelConfig {
  apiKey?: string | null
  model?: string | null
  hasKey?: boolean
  provider?: string | null
}

interface SaveResult {
  ok?: boolean
  error?: string
}

export function SettingsModels() {
  const { navigate } = useRoute()
  const [provider, setProvider] = useState(ZEN)
  const [apiKey, setApiKey] = useState('')
  const [showKey, setShowKey] = useState(false)
  const [model, setModel] = useState('')
  const [customModel, setCustomModel] = useState('')
  const [saved, setSaved] = useState<ModelConfig | null>(null)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState<{ ok: boolean; text: string } | null>(null)

  useEffect(() => {
    const config = bridge.callJson<ModelConfig>('getModelConfig')
    if (config) {
      setSaved(config)
      const current = config.model ?? ''
      // The provider follows the saved model when the config does not say one
      const prov = config.provider === GO || current.startsWith('opencode-go/') ? GO : ZEN
      setProvider(prov)
      // Pre-fill the form with what is saved; a custom model goes into the custom field
      if (current && (prov === GO ? GO_MODELS : ZEN_MODELS).includes(current)) {
        setModel(current)
      } else if (current) {
        setModel(CUSTOM)
        setCustomModel(current)
      } else {
        setModel('')
      }
      setApiKey(config.apiKey ?? '')
    }
  }, [])

  function handleSave() {
    setBusy(true)
    setNotice(null)
    const chosen = model === CUSTOM ? customModel.trim() : model
    const result = bridge.callJson<SaveResult>(
      'saveModelConfig',
      JSON.stringify({ provider, apiKey: provider === ZEN ? apiKey.trim() : '', model: chosen }),
    )
    setBusy(false)
    if (result?.ok) {
      setSaved({
        provider,
        apiKey: provider === ZEN ? apiKey.trim() || null : null,
        model: chosen || null,
        hasKey: provider === ZEN && !!apiKey.trim(),
      })
      setNotice({ ok: true, text: t('models_saved') })
    } else {
      setNotice({ ok: false, text: result?.error || t('models_save_failed') })
    }
  }

  const models = provider === GO ? GO_MODELS : ZEN_MODELS

  return (
    <div className="page">
      <div className="page-header">
        <button className="back-btn" onClick={() => navigate('/settings')}>←</button>
        <div className="page-title">{t('models_title')}</div>
      </div>

      <div style={{ fontSize: 14, color: 'var(--text-secondary)', marginBottom: 20, lineHeight: 1.6 }}>
        {t('models_desc')}
      </div>

      {/* Provider */}
      <div className="section-title">{t('models_provider')}</div>
      <div className="card">
        <select
          className="field-select"
          value={provider}
          onChange={e => setProvider(e.target.value === GO ? GO : ZEN)}
        >
          <option value={ZEN}>{t('models_provider_opencode')}</option>
          <option value={GO}>{t('models_provider_go')}</option>
        </select>
        {provider === GO && (
          <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 8, lineHeight: 1.5 }}>
            {t('models_provider_go_note')}
          </div>
        )}
      </div>

      {/* API key (Zen only; the Go subscription signs in through opencode) */}
      {provider === ZEN && (
        <>
          <div className="section-title">{t('models_api_key')}</div>
          <div className="card">
            <div style={{ fontSize: 13, color: 'var(--text-secondary)', marginBottom: 8, lineHeight: 1.5 }}>
              {t('models_api_key_hint')}
            </div>
            <div style={{ display: 'flex', gap: 8 }}>
              <input
                className="field-input"
                style={{ flex: 1 }}
                type={showKey ? 'text' : 'password'}
                value={apiKey}
                placeholder={t('models_api_key_placeholder')}
                autoComplete="off"
                autoCapitalize="off"
                spellCheck={false}
                onChange={e => setApiKey(e.target.value)}
              />
              <button className="btn btn-small btn-secondary" onClick={() => setShowKey(v => !v)}>
                {showKey ? t('models_hide') : t('models_show')}
              </button>
            </div>
            <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 8 }}>
              {saved?.hasKey ? t('models_api_key_set') : t('models_api_key_unset')}
            </div>
          </div>
        </>
      )}

      {/* Default model */}
      <div className="section-title">{t('models_model')}</div>
      <div className="card">
        <div style={{ fontSize: 13, color: 'var(--text-secondary)', marginBottom: 8, lineHeight: 1.5 }}>
          {t('models_model_hint')}
        </div>
        <select className="field-select" value={model} onChange={e => setModel(e.target.value)}>
          <option value="">{t('models_model_none')}</option>
          {models.map(m => (
            <option key={m} value={m}>{m}</option>
          ))}
          <option value={CUSTOM}>{t('models_model_custom')}</option>
        </select>
        {model === CUSTOM && (
          <input
            className="field-input"
            style={{ marginTop: 8 }}
            type="text"
            value={customModel}
            placeholder={provider === GO ? 'opencode-go/<model>' : 'opencode/<model>'}
            autoComplete="off"
            autoCapitalize="off"
            spellCheck={false}
            onChange={e => setCustomModel(e.target.value)}
          />
        )}
        {saved?.model && (
          <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 8 }}>
            {t('models_current_model')}: {saved.model}
          </div>
        )}
      </div>

      {/* Save */}
      <div style={{ marginTop: 20 }}>
        <button className="btn btn-primary" style={{ width: '100%' }} disabled={busy} onClick={handleSave}>
          {busy ? t('models_saving') : t('models_save')}
        </button>
      </div>

      {notice && (
        <div
          className="card"
          style={{
            marginTop: 16,
            fontSize: 14,
            color: notice.ok ? 'var(--success)' : 'var(--error)',
          }}
        >
          {notice.text}
        </div>
      )}

      <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 16, lineHeight: 1.6 }}>
        {t('models_note')}
      </div>
    </div>
  )
}