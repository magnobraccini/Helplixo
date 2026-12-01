import { Portaria } from '../login/Portaria'
import { useTema } from '../tema/useTema'
import { TelaAdmin } from './TelaAdmin'

/** A página do Helplixo Admin: o tema escolhido no Helplixo, a entrada com login e a tela de administração. */
export function RaizAdmin() {
  useTema()
  return <Portaria titulo="Helplixo Admin">{(usuario, aoSair) => <TelaAdmin usuario={usuario} aoSair={aoSair} />}</Portaria>
}
