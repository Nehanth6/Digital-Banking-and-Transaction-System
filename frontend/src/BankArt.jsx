export default function BankArt() {
  return <svg className="bank-art" viewBox="0 0 560 350" fill="none" aria-hidden="true">
    <defs>
      <linearGradient id="stone" x1="0" x2="1" y1="0" y2="1">
        <stop stopColor="#a4f6df" /><stop offset="1" stopColor="#2da694" />
      </linearGradient>
      <linearGradient id="shade"><stop stopColor="#174d60"/><stop offset="1" stopColor="#0b293f"/></linearGradient>
      <g id="column">
        <path d="M0 0h39v9h-4v87h5v10H-1V96h5V9H0Z" fill="url(#stone)"/>
        <path d="M27 9h8v87h-8zM0 6h39v4H0zM4 93h31v4H4z" fill="#288a84"/>
        <path d="M10 16v72m6-72v72m6-72v72" stroke="#defdf6" strokeWidth="2"/>
      </g>
    </defs>
    {Array.from({length:17},(_,i)=><circle key={i} cx="281" cy="202" r={115+i*5} stroke="#56dcb9" strokeOpacity=".14"/>)}
    <path d="M20 290h520M58 301h444M105 312h350" stroke="#75dbcf" opacity=".4"/>
    <path d="M125 280V152h277v128" fill="url(#shade)"/>
    <path d="M107 136 264 53l160 83v13H107z" fill="url(#stone)"/>
    <path d="m264 53 54 9 152 80v13l-46-6v-13zM402 149l52 6v125h-52z" fill="#20746e"/>
    <path d="M138 132 264 67l126 65z" fill="#103f53" stroke="#e3fff8" strokeWidth="2"/>
    <circle cx="264" cy="108" r="18" fill="#76ebca"/>
    <path d="M256 117V99l16 18V99" stroke="#113c4f" strokeWidth="4" strokeLinejoin="round"/>
    <path d="M118 149h294v10H118zM118 265h294v9H118zM109 274h312v8H109zM99 282h332v8H99z" fill="url(#stone)" stroke="#226b70"/>
    {[132,189,246,303,360].map(x=><use key={x} href="#column" x={x} y="159"/>)}
    <path d="m412 265 52 6v8l10 2v9h-43v-8h-10v-8h-9z" fill="#258379"/>
    <path d="M405 180q24 19 55 21v32q0 43-55 66-55-23-55-66v-32q31-2 55-21Z" fill="#0c344b" stroke="#a5ffe6" strokeWidth="4"/>
    <path d="M405 191q20 15 46 17v25q0 36-46 56-46-20-46-56v-25q26-2 46-17Z" fill="#10a783"/>
    <path d="m382 235 16 16 29-33" stroke="white" strokeWidth="8" strokeLinecap="round" strokeLinejoin="round"/>
    <path d="M90 155v24m-12-12h24M411 62v18m-9-9h18M483 168v12m-6-6h12" stroke="#87eacc" strokeWidth="2"/>
  </svg>
}
