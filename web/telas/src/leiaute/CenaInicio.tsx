// A capa do Início: o Zenas (o macaco do Helplixo) trabalhando na mesa, com dois fundos possíveis.
// Mesmo traço das outras capas: contorno com t.ink, preenchimentos da paleta e a "sombra" deslocada 6px.
// Composição pensada para a faixa do meio (y 64–236), que é o que aparece em monitores largos.
import { PALETAS_CAPA, type CapaPaleta, type FundoInicio } from './capaPaletas'

/** O céu noturno da janela usa as cores da capa noturna, mesmo com o resto da cena clara. */
const NOITE = PALETAS_CAPA.noite

type Props = { t: CapaPaleta; noite: boolean; fundo: FundoInicio }

const TRACO = { strokeWidth: 2.6, strokeLinecap: 'round', strokeLinejoin: 'round' } as const

/** Estrelinha de 4 pontas (a mesma das outras capas). */
function Brilho({ x, y, r = 15, t }: { x: number; y: number; r?: number; t: CapaPaleta }) {
  const m = r * 0.2
  return <path d={`M${x} ${y - r} L${x + m} ${y - m} L${x + r} ${y} L${x + m} ${y + m} L${x} ${y + r} L${x - m} ${y + m} L${x - r} ${y} L${x - m} ${y - m} Z`} fill={t.ink} opacity="0.6" />
}

/** Sol com raios ou lua crescente (a lua às 18h, o sol às 6h). */
function SolOuLua({ x, y, r, noite, t }: { x: number; y: number; r: number; noite: boolean; t: CapaPaleta }) {
  if (noite) {
    return <path d={`M${x - r * 0.4} ${y - r} A${r} ${r} 0 1 0 ${x + r * 0.8} ${y + r * 0.6} A${r * 0.78} ${r * 0.78} 0 1 1 ${x - r * 0.4} ${y - r} Z`} fill={t.blobA} stroke={t.ink} {...TRACO} />
  }
  const raios = [0, 45, 90, 135, 180, 225, 270, 315].map((g) => {
    const a = (g * Math.PI) / 180
    const de = r + 8
    const ate = r + 18
    return `M${(x + Math.cos(a) * de).toFixed(1)} ${(y + Math.sin(a) * de).toFixed(1)} L${(x + Math.cos(a) * ate).toFixed(1)} ${(y + Math.sin(a) * ate).toFixed(1)}`
  })
  return (
    <g stroke={t.ink} {...TRACO}>
      <circle cx={x} cy={y} r={r} fill={t.blobA} />
      <path d={raios.join(' ')} fill="none" />
    </g>
  )
}

/* ---------------------------------------------------------------- fundos */

function Escritorio({ t, noite }: { t: CapaPaleta; noite: boolean }) {
  return (
    <g>
      {/* chão */}
      <path d="M0 232 H1440 V300 H0 Z" fill={t.sage} opacity="0.4" />
      <path d="M0 232 H1440" stroke={t.ink} strokeWidth="2.4" opacity="0.5" />

      {/* janela com o céu: sol de dia; à noite (ou no tema escuro), céu escuro com lua e estrelas */}
      <defs>
        <clipPath id="capa-janela"><rect x="160" y="78" width="200" height="116" rx="4" /></clipPath>
      </defs>
      <rect x="152" y="70" width="216" height="132" rx="8" fill={t.blobB} transform="translate(6 6)" />
      <rect x="152" y="70" width="216" height="132" rx="8" fill={t.card} stroke={t.ink} {...TRACO} />
      <g clipPath="url(#capa-janela)">
        <rect x="160" y="78" width="200" height="116" fill={noite ? NOITE.bg : t.mask} />
        <path d="M150 196 C200 160 250 176 290 168 C320 162 344 172 372 166 L372 200 L150 200 Z" fill={noite ? NOITE.sage : t.sage} stroke={t.ink} strokeWidth="2.2" />
        {noite ? (
          /* lua crescente clara: o céu "morde" um círculo amarelo */
          <g>
            <circle cx="212" cy="118" r="19" fill={t.blobA} />
            <circle cx="222" cy="110" r="16" fill={NOITE.bg} />
          </g>
        ) : (
          <SolOuLua x={214} y={118} r={17} noite={false} t={t} />
        )}
        {noite ? (
          <g fill={t.mask} data-estrelas="">
            <circle cx="292" cy="98" r="2.6" /><circle cx="326" cy="124" r="2" /><circle cx="262" cy="134" r="1.8" /><circle cx="340" cy="92" r="1.6" />
          </g>
        ) : (
          <path d="M290 112 C290 102 304 98 312 106 C318 96 336 98 338 110 C348 110 352 122 344 126 L294 126 C286 126 284 116 290 112 Z" fill={t.card} stroke={t.ink} strokeWidth="2.2" strokeLinejoin="round" />
        )}
      </g>
      <path d="M260 78 V194 M160 136 H360" stroke={t.ink} strokeWidth="2.6" />
      <rect x="142" y="196" width="236" height="12" rx="4" fill={t.blobA} stroke={t.ink} {...TRACO} />
      {/* cacto no parapeito */}
      <g stroke={t.ink} {...TRACO}>
        <path d="M330 196 L326 176 H352 L348 196 Z" fill={t.blobB} />
        <path d="M333 176 C331 152 345 150 345 160 L345 176 Z" fill={t.sage} />
      </g>

      {/* prateleira com pastas e livros */}
      <g transform="translate(6 6)" fill={t.blobB}><rect x="470" y="90" width="190" height="10" rx="3" /></g>
      <g stroke={t.ink} {...TRACO}>
        <rect x="484" y="52" width="20" height="38" rx="2" fill={t.blobB} />
        <rect x="506" y="58" width="16" height="32" rx="2" fill={t.sage} />
        <rect x="524" y="48" width="22" height="42" rx="2" fill={t.blobA} />
        <path d="M552 90 L566 56 L582 62 L568 90 Z" fill={t.card} />
        <rect x="608" y="68" width="30" height="22" rx="4" fill={t.mask} />
        <rect x="470" y="90" width="190" height="10" rx="3" fill={t.blobA} />
        <path d="M490 100 L498 112 M640 100 L632 112" fill="none" />
        <path d="M530 62 H540 M530 70 H540" fill="none" strokeWidth="2" />
      </g>

      {/* planta grande no chão, entre a janela e a mesa */}
      <g stroke={t.ink} {...TRACO}>
        <path d="M640 156 C612 140 600 112 606 98 C628 108 642 132 640 156 Z" fill={t.sage} />
        <path d="M650 150 C660 122 684 110 700 116 C694 138 674 152 650 150 Z" fill={t.sage} />
        <path d="M644 170 C618 168 596 150 594 136 C618 136 638 150 644 170 Z" fill={t.sage} />
        <path d="M646 196 V140" fill="none" />
        <path d="M618 196 H674 L666 236 H626 Z" fill={t.blobB} />
      </g>

      {/* relógio de parede */}
      <circle cx="1236" cy="104" r="28" fill={t.blobB} transform="translate(5 5)" />
      <g stroke={t.ink} {...TRACO}>
        <circle cx="1236" cy="104" r="28" fill={t.card} />
        <path d="M1236 82 V86 M1236 122 V126 M1214 104 H1218 M1254 104 H1258" fill="none" />
        <path d="M1236 104 V90 M1236 104 L1248 110" fill="none" strokeWidth="3" />
      </g>

      {/* quadro de avisos com bilhetes */}
      <rect x="1318" y="78" width="104" height="96" rx="6" fill={t.blobB} transform="translate(6 6)" />
      <g stroke={t.ink} {...TRACO}>
        <rect x="1318" y="78" width="104" height="96" rx="6" fill={t.blobA} />
        <rect x="1330" y="90" width="36" height="34" rx="2" fill={t.card} transform="rotate(-6 1348 107)" />
        <rect x="1374" y="94" width="36" height="34" rx="2" fill={t.sage} transform="rotate(5 1392 111)" />
        <rect x="1340" y="132" width="40" height="32" rx="2" fill={t.card} transform="rotate(3 1360 148)" />
        <path d="M1336 104 H1358 M1346 144 H1370 M1346 152 H1364" fill="none" strokeWidth="2" />
      </g>
      <g fill={t.blobB} stroke={t.ink} strokeWidth="1.8">
        <circle cx="1348" cy="92" r="4" /><circle cx="1392" cy="96" r="4" /><circle cx="1360" cy="134" r="4" />
      </g>
    </g>
  )
}

function Perifericos({ t, noite }: { t: CapaPaleta; noite: boolean }) {
  return (
    <g>
      {/* colinas ao fundo, como na capa antiga */}
      <path d="M0 200 C180 150 340 186 520 168 C700 150 820 196 1000 178 C1180 160 1320 188 1440 170 L1440 300 L0 300 Z" fill={t.sage} opacity="0.5" />
      <path d="M0 238 C220 214 420 240 640 228 C860 216 1060 244 1260 232 C1340 228 1400 230 1440 226 L1440 300 L0 300 Z" fill={t.sage} stroke={t.ink} strokeWidth="2.6" strokeLinejoin="round" />
      <SolOuLua x={664} y={92} r={22} noite={noite} t={t} />

      {/* impressora soltando um chamado */}
      <g transform="translate(6 6)" fill={t.blobB}><rect x="160" y="128" width="150" height="70" rx="10" /></g>
      <g stroke={t.ink} {...TRACO}>
        <path d="M184 128 L190 96 H282 L288 128 Z" fill={t.card} />
        <rect x="160" y="128" width="150" height="70" rx="10" fill={t.blobA} />
        <rect x="184" y="150" width="102" height="10" rx="3" fill={t.ink} opacity="0.85" />
        <path d="M192 156 L188 214 L280 220 L282 156" fill={t.card} />
        <path d="M200 176 H262 M200 190 H250 M200 204 H238" fill="none" strokeWidth="2.2" />
        <circle cx="292" cy="140" r="5" fill={t.sage} />
      </g>

      {/* teclas Ctrl Alt Del flutuando */}
      {[
        { x: 360, y: 74, g: -8, txt: 'Ctrl' },
        { x: 438, y: 96, g: 5, txt: 'Alt' },
        { x: 510, y: 70, g: -4, txt: 'Del' },
      ].map((k) => (
        <g key={k.txt} transform={`rotate(${k.g} ${k.x + 30} ${k.y + 24})`}>
          <rect x={k.x} y={k.y} width="60" height="48" rx="9" fill={t.blobB} transform="translate(5 5)" />
          <rect x={k.x} y={k.y} width="60" height="48" rx="9" fill={t.card} stroke={t.ink} {...TRACO} />
          <rect x={k.x + 7} y={k.y + 6} width="46" height="30" rx="6" fill="none" stroke={t.ink} strokeWidth="1.8" opacity="0.5" />
          <text x={k.x + 30} y={k.y + 28} textAnchor="middle" fontFamily="Fraunces, Georgia, serif" fontSize="17" fontWeight="600" fill={t.ink}>{k.txt}</text>
        </g>
      ))}

      {/* mouse com o fio enrolado */}
      <path d="M428 186 C398 176 392 150 418 144 C446 138 452 164 486 150 C508 140 520 160 540 156" fill="none" stroke={t.ink} strokeWidth="2.4" strokeLinecap="round" />
      <g transform="rotate(-14 560 178)">
        <path d="M540 160 C540 146 580 146 580 160 L580 192 C580 214 540 214 540 192 Z" fill={t.blobA} transform="translate(5 5)" />
        <g stroke={t.ink} {...TRACO}>
          <path d="M540 160 C540 146 580 146 580 160 L580 192 C580 214 540 214 540 192 Z" fill={t.card} />
          <path d="M560 150 V174 M540 174 H580" fill="none" />
          <rect x="556" y="158" width="8" height="12" rx="4" fill={t.sage} />
        </g>
      </g>

      {/* pendrive e CD do lado direito */}
      <g transform="rotate(-16 1334 207) translate(100 116)">
        <rect x="1222" y="76" width="64" height="30" rx="7" fill={t.blobA} transform="translate(5 5)" />
        <g stroke={t.ink} {...TRACO}>
          <rect x="1286" y="82" width="22" height="18" rx="2" fill={t.card} />
          <rect x="1222" y="76" width="64" height="30" rx="7" fill={t.blobB} />
          <path d="M1292 88 h4 M1300 88 h4" fill="none" strokeWidth="2" />
          <circle cx="1238" cy="91" r="4" fill={t.card} />
        </g>
      </g>
      <circle cx="1378" cy="130" r="38" fill={t.blobA} transform="translate(6 6)" />
      <g stroke={t.ink} {...TRACO}>
        <circle cx="1378" cy="130" r="38" fill={t.card} />
        <circle cx="1378" cy="130" r="26" fill="none" opacity="0.4" strokeWidth="2" />
        <circle cx="1378" cy="130" r="10" fill={t.sage} />
        <circle cx="1378" cy="130" r="3" fill={t.ink} />
        <path d="M1356 104 A34 34 0 0 1 1400 104" fill="none" strokeWidth="2" opacity="0.6" />
      </g>

      {/* cabo de rede solto, ao fundo à esquerda */}
      <path d="M40 120 C80 100 92 150 120 140" fill="none" stroke={t.ink} strokeWidth="2.4" strokeLinecap="round" />
      <g stroke={t.ink} {...TRACO}>
        <rect x="118" y="128" width="26" height="24" rx="4" fill={t.sage} />
        <path d="M144 132 H156 V148 H144" fill={t.card} />
      </g>
    </g>
  )
}

/* ---------------------------------------------------------------- a mesa e o Zenas */

/** Mesa, monitor com um chamado, teclado e caneca. "extra" = o que fica na ponta direita da mesa. */
function Mesa({ t, fundo }: { t: CapaPaleta; fundo: FundoInicio }) {
  return (
    <g>
      {/* sombras deslocadas */}
      <g transform="translate(6 6)">
        <rect x="790" y="94" width="156" height="104" rx="9" fill={t.blobB} />
        <path d="M726 212 H1296 L1314 228 H708 Z" fill={t.blobB} />
        <rect x="708" y="228" width="606" height="80" fill={t.blobB} />
      </g>

      {/* monitor: um chamado sendo resolvido */}
      <g stroke={t.ink} {...TRACO}>
        <path d="M860 198 V214 M836 214 H884" fill="none" strokeWidth="3.2" />
        <rect x="790" y="94" width="156" height="104" rx="9" fill={t.card} />
        <rect x="801" y="105" width="134" height="76" rx="4" fill={t.blobA} />
        <rect x="810" y="114" width="116" height="58" rx="4" fill={t.card} strokeWidth="2.2" />
        <path d="M820 146 H880 M820 158 H866" fill="none" strokeWidth="2.2" />
        <circle cx="905" cy="152" r="11" fill={t.sage} strokeWidth="2.2" />
        <path d="M900 152 L904 156 L911 148" fill="none" strokeWidth="2.4" />
        <circle cx="868" cy="189" r="2.4" fill={t.ink} strokeWidth="0" />
      </g>
      <text x="820" y="135" fontFamily="Fraunces, Georgia, serif" fontSize="15" fontWeight="600" fill={t.ink}>#1045</text>

      {/* tampo e frente da mesa, com gavetas */}
      <g stroke={t.ink} {...TRACO}>
        <path d="M726 212 H1296 L1314 228 H708 Z" fill={t.blobA} />
        <rect x="708" y="228" width="606" height="80" fill={t.card} />
        <rect x="726" y="240" width="120" height="34" rx="4" fill="none" opacity="0.7" />
        <rect x="1176" y="240" width="120" height="34" rx="4" fill="none" opacity="0.7" />
        <path d="M772 257 H800 M1222 257 H1250" fill="none" strokeWidth="3.2" />
      </g>

      {/* caneca de café fumegando */}
      <g stroke={t.ink} {...TRACO}>
        <path d="M1128 216 C1136 196 1124 190 1132 176" fill="none" opacity="0.8" />
        <path d="M1144 216 C1152 198 1140 190 1148 178" fill="none" opacity="0.6" />
        <path d="M1150 200 C1166 200 1166 220 1148 218" fill="none" />
        <path d="M1120 194 L1122 214 Q1123 220 1130 220 L1142 220 Q1149 220 1150 214 L1152 194 Z" fill={t.card} />
        <path d="M1121 202 H1151" fill="none" stroke={t.blobB} strokeWidth="5" />
        <path d="M1121 202 H1151" fill="none" opacity="0.4" strokeWidth="1.6" />
      </g>

      {fundo === 'escritorio' ? (
        /* luminária de mesa */
        <g stroke={t.ink} {...TRACO}>
          <path d="M1262 218 H1300" fill="none" strokeWidth="3.4" />
          <path d="M1281 218 L1268 176 L1240 158" fill="none" strokeWidth="3" />
          <path d="M1222 140 L1262 156 L1246 182 Z" fill={t.blobB} />
          <circle cx="1268" cy="176" r="4" fill={t.card} />
        </g>
      ) : (
        /* roteador com o sinal do Wi-Fi */
        <g stroke={t.ink} {...TRACO}>
          <path d="M1240 192 L1232 150 M1290 192 L1298 150" fill="none" strokeWidth="3" />
          <rect x="1226" y="190" width="78" height="26" rx="7" fill={t.sage} />
          <g fill={t.blobA} strokeWidth="1.6"><circle cx="1244" cy="203" r="3.2" /><circle cx="1258" cy="203" r="3.2" /><circle cx="1272" cy="203" r="3.2" /></g>
          <path d="M1250 140 Q1265 128 1280 140 M1240 128 Q1265 108 1290 128 M1230 116 Q1265 88 1300 116" fill="none" strokeWidth="2.4" />
        </g>
      )}
    </g>
  )
}

/**
 * O Zenas: a cabeça é a mesma da capa antiga (headset, máscara, topete), em escala menor,
 * olhando para o monitor; o corpo e os braços são novos, com as mãos no teclado.
 */
function ZenasAtras({ t }: { t: CapaPaleta }) {
  // cabeça antiga (centro 1012,140) → centro 1010,120, escala 0.82
  const cabeca = 'translate(180.2 5.2) scale(0.82)'
  return (
    <g>
      {/* rabo enrolado, saindo de trás da cadeira */}
      <path d="M1060 206 C1096 204 1104 170 1090 158 C1078 148 1064 160 1074 170" fill="none" stroke={t.ink} strokeWidth="11" strokeLinecap="round" />
      <path d="M1060 206 C1096 204 1104 170 1090 158 C1078 148 1064 160 1074 170" fill="none" stroke={t.skin} strokeWidth="6.5" strokeLinecap="round" />

      {/* encosto da cadeira */}
      <path d="M944 216 C940 176 956 160 1010 160 C1064 160 1080 176 1076 216 Z" fill={t.sage} stroke={t.ink} {...TRACO} />

      {/* corpo (camiseta) */}
      <path d="M960 230 C958 202 976 182 1010 181 C1044 182 1062 202 1060 230 Z" fill={t.blobB} transform="translate(5 5)" opacity="0.55" />
      <path d="M960 230 C958 202 976 182 1010 181 C1044 182 1062 202 1060 230 Z" fill={t.blobB} stroke={t.ink} {...TRACO} />
      <path d="M992 184 Q1010 196 1028 184" fill="none" stroke={t.ink} {...TRACO} />

      {/* cabeça: preenchimentos deslocados, depois o contorno */}
      <g transform={cabeca}>
        <g transform="translate(6 6)">
          <circle cx="940" cy="146" r="22" fill={t.skin} /><circle cx="1084" cy="146" r="22" fill={t.skin} />
          <path d="M950 142 C948 100 980 76 1014 77 C1050 78 1076 104 1074 144 C1072 184 1046 204 1012 203 C976 202 952 182 950 142 Z" fill={t.skin} />
          <path d="M974 154 C970 126 992 116 1012 130 C1032 116 1054 126 1050 154 C1048 182 1030 194 1012 194 C994 194 976 182 974 154 Z" fill={t.mask} />
          <rect x="926" y="122" width="20" height="38" rx="9" fill={t.sage} /><rect x="1078" y="122" width="20" height="38" rx="9" fill={t.sage} />
        </g>
        <g fill="none" stroke={t.ink} strokeWidth="2.9" strokeLinecap="round" strokeLinejoin="round">
          <circle cx="940" cy="146" r="22" /><circle cx="940" cy="146" r="10" />
          <circle cx="1084" cy="146" r="22" /><circle cx="1084" cy="146" r="10" />
          <path d="M950 142 C948 100 980 76 1014 77 C1050 78 1076 104 1074 144 C1072 184 1046 204 1012 203 C976 202 952 182 950 142 Z" />
          <path d="M992 84 C998 74 1006 80 1010 72 C1014 82 1024 76 1028 86" />
          <path d="M974 154 C970 126 992 116 1012 130 C1032 116 1054 126 1050 154 C1048 182 1030 194 1012 194 C994 194 976 182 974 154 Z" />
          <path d="M1000 177 Q1012 186 1024 177" />
          <path d="M942 132 C946 58 1078 58 1082 132" strokeWidth="4" />
          <rect x="926" y="122" width="20" height="38" rx="9" /><rect x="1078" y="122" width="20" height="38" rx="9" />
          <path d="M934 158 C928 192 954 206 984 198" />
        </g>
        <g fill={t.ink}>
          {/* olhando para o monitor, à esquerda */}
          <circle cx="991" cy="147" r="5" /><circle cx="1023" cy="147" r="5" />
          <circle cx="1006" cy="166" r="2.2" /><circle cx="1018" cy="166" r="2.2" />
          <circle cx="986" cy="198" r="5.5" />
        </g>
      </g>

    </g>
  )
}

/** Na frente da mesa: braços, teclado, mãos e o nome. */
function ZenasFrente({ t }: { t: CapaPaleta }) {
  return (
    <g>
      {/* braços até o teclado: contorno grosso por baixo, pele por cima */}
      <g fill="none" strokeLinecap="round">
        <path d="M972 196 C956 206 958 220 978 222" stroke={t.ink} strokeWidth="17" />
        <path d="M1048 196 C1064 206 1062 220 1042 222" stroke={t.ink} strokeWidth="17" />
        <path d="M972 196 C956 206 958 220 978 222" stroke={t.skin} strokeWidth="11.5" />
        <path d="M1048 196 C1064 206 1062 220 1042 222" stroke={t.skin} strokeWidth="11.5" />
      </g>

      {/* teclado no tampo, com as mãos em cima */}
      <g stroke={t.ink} {...TRACO}>
        <path d="M952 226 L960 214 H1060 L1068 226 Z" fill={t.card} />
        <path d="M966 218 H1054 M962 222 H1058" fill="none" strokeWidth="1.6" strokeDasharray="5 3" opacity="0.7" />
        <ellipse cx="984" cy="218" rx="11" ry="7" fill={t.mask} />
        <ellipse cx="1036" cy="218" rx="11" ry="7" fill={t.mask} />
      </g>

      {/* o nome, à mão */}
      <text x="1112" y="98" fontFamily="Caveat, cursive" fontSize="30" fontWeight="600" fill={t.ink}>Zenas</text>
      <path d="M1108 98 C1096 102 1092 110 1094 120" fill="none" stroke={t.ink} strokeWidth="2.2" strokeLinecap="round" />
      <path d="M1088 114 L1094 122 L1101 115" fill="none" stroke={t.ink} strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" />
    </g>
  )
}

export function CenaInicio({ t, noite, fundo }: Props) {
  return (
    <g>
      {fundo === 'escritorio' ? <Escritorio t={t} noite={noite} /> : <Perifericos t={t} noite={noite} />}
      <ZenasAtras t={t} />
      <Mesa t={t} fundo={fundo} />
      <ZenasFrente t={t} />
      <Brilho x={fundo === 'escritorio' ? 740 : 1150} y={fundo === 'escritorio' ? 70 : 60} t={t} />
      <Brilho x={fundo === 'escritorio' ? 1170 : 980} y={fundo === 'escritorio' ? 150 : 62} r={10} t={t} />
    </g>
  )
}
