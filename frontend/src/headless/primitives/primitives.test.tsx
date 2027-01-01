import { render, renderHook, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'

import { Dialog } from '../Dialog'
import { FloatingPortal, firstEnabled, lastEnabled, stepEnabled, useMenu, useTypeahead } from '.'

const items = [{ disabled: true }, {}, { disabled: true }, {}, {}]

describe('list navigation', () => {
  it('finds the first and last enabled items', () => {
    expect(firstEnabled(items)).toBe(1)
    expect(lastEnabled(items)).toBe(4)
    expect(firstEnabled([{ disabled: true }])).toBe(-1)
  })

  it('steps over disabled items, stopping at the edges unless it wraps', () => {
    expect(stepEnabled(items, 1, 1)).toBe(3)
    expect(stepEnabled(items, 4, 1)).toBe(4)
    expect(stepEnabled(items, 4, 1, true)).toBe(1)
    expect(stepEnabled(items, 1, -1, true)).toBe(4)
    expect(stepEnabled(items, -1, -1)).toBe(4)
  })

  it('matches typed prefixes after the current item', () => {
    const { result } = renderHook(() => useTypeahead())
    const labels = ['Apple', 'Banana', 'Blueberry', 'Cherry']
    const enabled = labels.map(() => ({}))
    expect(result.current('b', labels, enabled, 0)).toBe(1)
    expect(result.current('l', labels, enabled, 1)).toBe(2)
  })
})

function TwoDialogs() {
  const [outer, setOuter] = useState(false)
  const [inner, setInner] = useState(false)
  return (
    <>
      <button type="button" onClick={() => setOuter(true)}>
        Open outer
      </button>
      <Dialog open={outer} onClose={() => setOuter(false)} title="Outer">
        <button type="button" onClick={() => setInner(true)}>
          Open inner
        </button>
        <Dialog open={inner} onClose={() => setInner(false)} title="Inner">
          <input aria-label="Reason" data-autofocus />
        </Dialog>
      </Dialog>
    </>
  )
}

describe('modals', () => {
  it('makes the page inert and locks scrolling while open, and undoes both on close', async () => {
    const { container } = render(<TwoDialogs />)
    const host = container
    await userEvent.click(screen.getByRole('button', { name: 'Open outer' }))
    expect(host).toHaveAttribute('inert')
    expect(document.documentElement.style.overflow).toBe('hidden')

    await userEvent.keyboard('{Escape}')
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(host).not.toHaveAttribute('inert')
    expect(document.documentElement.style.overflow).toBe('')
  })

  it('closes only the top dialog on Escape and returns focus to its opener', async () => {
    render(<TwoDialogs />)
    await userEvent.click(screen.getByRole('button', { name: 'Open outer' }))
    const openInner = screen.getByRole('button', { name: 'Open inner' })
    await userEvent.click(openInner)
    expect(screen.getByRole('textbox', { name: 'Reason' })).toHaveFocus()

    await userEvent.keyboard('{Escape}')
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Inner' })).not.toBeInTheDocument())
    expect(screen.getByRole('dialog', { name: 'Outer' })).toBeInTheDocument()
    expect(openInner).toHaveFocus()
  })

  it('keeps Tab inside the dialog', async () => {
    render(
      <Dialog open onClose={() => {}} title="Trap" footer={<button type="button">Save</button>}>
        <input aria-label="Name" />
      </Dialog>,
    )
    const dialog = screen.getByRole('dialog')
    for (let press = 0; press < 5; press += 1) {
      await userEvent.tab()
      expect(dialog.contains(document.activeElement)).toBe(true)
    }
    await userEvent.tab({ shift: true })
    expect(dialog.contains(document.activeElement)).toBe(true)
  })

  it('closes on a click outside the panel but not inside it', async () => {
    const onClose = vi.fn()
    render(<Dialog open onClose={onClose} title="Outside" />)
    await userEvent.click(screen.getByRole('heading', { name: 'Outside' }))
    expect(onClose).not.toHaveBeenCalled()
    await userEvent.click(document.querySelector('[aria-hidden="true"]') as HTMLElement)
    expect(onClose).toHaveBeenCalledTimes(1)
  })
})

function Menu({ onAction }: { onAction: (index: number) => void }) {
  const actions = [{ label: 'Rename' }, { label: 'Delete', disabled: true }, { label: 'Duplicate' }]
  const menu = useMenu({ items: actions, onAction })
  return (
    <>
      <button {...menu.buttonProps}>Actions</button>
      {menu.open && (
        <FloatingPortal anchorRef={menu.buttonRef}>
          <div {...menu.menuProps}>
            {actions.map((action, index) => (
              <button key={action.label} type="button" {...menu.itemProps(index)}>
                {action.label}
              </button>
            ))}
          </div>
        </FloatingPortal>
      )}
    </>
  )
}

describe('useMenu', () => {
  it('opens from the keyboard with focus in the menu, skips disabled items and runs the chosen one', async () => {
    const onAction = vi.fn()
    render(<Menu onAction={onAction} />)
    const button = screen.getByRole('button', { name: 'Actions' })
    button.focus()
    await userEvent.keyboard('{Enter}')
    const menu = await screen.findByRole('menu', { name: 'Actions' })
    expect(menu).toHaveFocus()
    expect(button).toHaveAttribute('aria-expanded', 'true')

    await userEvent.keyboard('{ArrowDown}')
    expect(menu).toHaveAttribute('aria-activedescendant', screen.getByRole('menuitem', { name: 'Duplicate' }).id)
    await userEvent.keyboard('{Enter}')
    expect(onAction).toHaveBeenCalledWith(2)
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
    expect(button).toHaveFocus()
  })

  it('closes on Escape without running anything', async () => {
    const onAction = vi.fn()
    render(<Menu onAction={onAction} />)
    await userEvent.click(screen.getByRole('button', { name: 'Actions' }))
    await screen.findByRole('menu')
    await userEvent.keyboard('{Escape}')
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
    expect(onAction).not.toHaveBeenCalled()
  })
})
