import { render, screen } from '@testing-library/react'

import { ArchivePrompt } from './ArchivePrompt'

describe('ArchivePrompt', () => {
  it('says the room is off sale while the archive is still being finished, with nothing left to press', () => {
    render(<ArchivePrompt roomName="Attic Single" state="pending" onArchive={vi.fn()} onKeep={vi.fn()} />)
    expect(screen.getByRole('status')).toHaveTextContent('Attic Single is off sale. It’s still being archived')
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })
})
