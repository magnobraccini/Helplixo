import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import '../index.css'
import '../leiaute/leiaute.css'
import '../inventario/inventario.css'
import '../chamados/chamados.css'
import { RaizAdmin } from './RaizAdmin'

// Helplixo Admin: uma página à parte (admin.html), para distribuir só a quem administra os logins.
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <RaizAdmin />
  </StrictMode>,
)
