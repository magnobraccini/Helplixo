import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.tsx'
import { ProvedorEdicao } from './edicao/ContextoEdicao'
import { Portaria } from './login/Portaria'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <Portaria>
      {(usuario, aoSair) => (
        <ProvedorEdicao>
          <App usuario={usuario} aoSair={aoSair} />
        </ProvedorEdicao>
      )}
    </Portaria>
  </StrictMode>,
)
