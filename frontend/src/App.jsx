import { ArrowUpRight, Ticket } from 'lucide-react'

function App() {
  return (
    <main className="flex min-h-screen items-center
                     justify-center bg-stone-50 px-6">

      <section className="w-full max-w-xl text-center">

        <div className="mx-auto mb-8 flex h-16 w-16
                        items-center justify-center
                        rounded-2xl bg-neutral-950 text-white">
          <Ticket size={32} strokeWidth={1.5} />
        </div>

        <p className="mb-4 text-xs font-semibold
                      uppercase tracking-[0.3em] text-stone-500">
          Introducing Eventora
        </p>

        <h1 className="text-5xl font-semibold
                       tracking-tight text-neutral-950
                       sm:text-7xl">
          Experiences
          worth showing up for.
        </h1>

        <p className="mx-auto mt-6 max-w-md
                      text-lg leading-relaxed text-stone-500">
          Discover extraordinary events and make your
          next unforgettable memory.
        </p>

        <span className="mt-8 inline-flex items-center gap-2
                         rounded-full bg-neutral-950 px-6
                         py-3 font-medium text-white">
          Coming soon
          <ArrowUpRight size={18} />
        </span>

        <p className="mt-12 text-xs text-stone-400">
          Eventora · Built for experiences.
        </p>

      </section>

    </main>
  )
}

export default App