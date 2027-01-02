// node --experimental-strip-types --test tests/turnGate.test.mjs
import test from 'node:test'
import assert from 'node:assert/strict'
import { acceptsTurn } from '../src/hooks/turnGate.ts'

test('late answers, previews, errors, audio and cards cannot overwrite a newer turn', () => {
  for (const type of ['reply','state','transcript','reply_preview','audio_out','error','confirmation_card','sale_finalized']) {
    assert.equal(acceptsTurn({type, turn: 4}, 5, true), false)
    assert.equal(acceptsTurn({type, turn: 6}, 5, true), false)
    assert.equal(acceptsTurn({type}, 5, true), false)
    assert.equal(acceptsTurn({type, turn: 5}, 5, true), true)
  }
})
test('old sockets can still speak the legacy protocol, history stays independent', () => {
  assert.ok(acceptsTurn({type:'history_page'},9,true))
  assert.ok(acceptsTurn({type:'reply'},9,false))
  assert.ok(!acceptsTurn({type:'reply',turn:8},9,false))
})
