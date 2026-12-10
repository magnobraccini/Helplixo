/** A lista de erros dos formulários do Estoque (o servidor confere tudo e responde {"erros": [...]}). */
export function Erros({ erros }: { erros: string[] }) {
  if (erros.length === 0) return null
  return (
    <div role="alert" className="lista-erros">
      {erros.map((er) => (
        <span key={er}>• {er}</span>
      ))}
    </div>
  )
}
