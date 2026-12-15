import { Icon } from '../components/Icon'

export function Install() {
  const steps = [
    { icon: 'share', text: <>Tap <b>•••</b> next to the address bar, then <b>Share</b></> },
    { icon: 'addHome', text: <>Scroll down and tap <b>Add to Home Screen</b></> },
    { icon: 'toggle', text: <>Leave <b>Open as Web App</b> on and tap <b>Add</b></> },
  ] as const
  return (
    <main className="screen install">
      <div className="icon" aria-hidden="true"><span className="n">75</span><span className="bar" /></div>
      <h1>Seventy-Five</h1>
      <p className="lead">Add it to your Home Screen so it opens full screen, like an app.</p>
      <ol className="steps" style={{ listStyle: 'none', margin: '30px 0 0' }}>
        {steps.map((s, i) => (
          <li key={i}>
            <span className="num">{i + 1}</span>
            <span className="t">{s.text}</span>
            <Icon name={s.icon} size={20} stroke={1.5} />
          </li>
        ))}
      </ol>
      <p className="foot">Then open Seventy-Five from your Home Screen. Your habits and weigh-ins are saved in the installed app, on this iPhone.</p>
    </main>
  )
}
