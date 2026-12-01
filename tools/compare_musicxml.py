#!/usr/bin/env python3
"""Compare a MusicXML file produced by auto-tabber against a hand-made reference.

Usage:
    python3 tools/compare_musicxml.py REFERENCE.xml APP.musicxml [--verbose N]

Both files are reduced to notes with a position (in quarter notes from the start), a MIDI pitch and a length.
If the reference has a notation staff and a TAB staff (as Guitar Pro exports do), only the TAB staff is used.

The app's bar grid starts where its beat tracker started, which may not be where the reference starts, so the
two are lined up first by trying every shift and keeping the one that matches the most pitches. Then:

Scored from broad to strict, since exact chords are the hardest thing to get right:

  structure   total length, bar count and time signature against the reference
  bars        how many bars are complete: the notes and rests in a bar must add up to its time signature
              (the exporter pads with rests, so this is easy to satisfy; the share of time in rests is shown too)
  onsets      how many reference note starts the app found (recall) and how many app starts were real (precision)
  root notes  the lowest note of each chord, the one that matters most: exact pitch and octave-agnostic
  durations   how often the app's note length equals the reference's on matched onsets
  fingering   of the notes with the right pitch, how many sit on the reference's exact string and fret
  chords      individual notes and whole chords, pitch included
  overall     a weighted score of the measures above (weights are at the top of this file)

Needs only the Python standard library.
"""
import argparse
import bisect
import collections
import sys
import xml.etree.ElementTree as ET

WEIGHTS = {
    'length': 5,
    'time signature': 5,
    'complete bars': 5,
    'onsets': 20,
    'root notes': 30,
    'durations': 15,
    'chords': 10,
    'fingering': 10,
}
STEP = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}
RUN_TOLERANCE = 4.0
ONSET_TOLERANCE = 0.125
POSITION_RESOLUTION = 1 / 24
SHIFT_RANGE = 16

def midi_of(note):
    pitch = note.find('pitch')
    return 12 * (int(pitch.findtext('octave')) + 1) + STEP[pitch.findtext('step')] + int(pitch.findtext('alter') or 0)

def tab_staff_number(part):
    for clef in part.iter('clef'):
        if clef.findtext('sign') == 'TAB':
            return int(clef.get('number') or 1) if part.find('.//staves') is not None else None
    return None

def parse(path):
    """Returns (notes, total_quarters, measures). Each note is a dict with q (start), dur, midi."""
    part = ET.parse(path).getroot().find('part')
    wanted_staff = tab_staff_number(part)
    notes, divisions, measure_start = [], None, 0.0
    beats, beat_type = 4, 4
    measures = []
    for measure in part.findall('measure'):
        attributes = measure.find('attributes')
        if attributes is not None:
            if attributes.findtext('divisions'):
                divisions = int(attributes.findtext('divisions'))
            if attributes.find('time') is not None:
                beats = int(attributes.findtext('time/beats'))
                beat_type = int(attributes.findtext('time/beat-type'))
        cursor = last = 0
        filled = 0
        resting = 0
        for element in measure:
            if element.tag == 'backup':
                cursor -= int(element.findtext('duration'))
            elif element.tag == 'forward':
                cursor += int(element.findtext('duration'))
            elif element.tag == 'note':
                duration = int(element.findtext('duration') or 0)
                if element.find('chord') is not None:
                    cursor -= last
                staff = int(element.findtext('staff') or 1)
                if element.find('chord') is None and (wanted_staff is None or staff == wanted_staff):
                    filled += duration
                    if element.find('rest') is not None:
                        resting += duration
                if element.find('rest') is None and (wanted_staff is None or staff == wanted_staff):
                    notes.append(dict(q=measure_start + cursor / divisions, dur=duration / divisions, midi=midi_of(element),
                                      string=int(element.findtext('.//string') or 0), fret=int(element.findtext('.//fret') or -1)))
                last = duration
                cursor += duration
        measures.append(dict(number=measure.get('number'), beats=beats, beat_type=beat_type,
                             length=beats * 4 / beat_type, filled=filled / divisions, resting=resting / divisions))
        measure_start += beats * 4 / beat_type
    return notes, measure_start, measures

def by_onset(notes):
    groups = collections.defaultdict(list)
    for note in notes:
        groups[round(note['q'], 4)].append(note)
    return dict(sorted(groups.items()))

def nearest(sorted_positions, position, tolerance):
    i = bisect.bisect_left(sorted_positions, position)
    candidates = [sorted_positions[j] for j in (i - 1, i) if 0 <= j < len(sorted_positions)]
    candidates = [c for c in candidates if abs(c - position) <= tolerance]
    return min(candidates, key=lambda c: abs(c - position)) if candidates else None

def best_shift(app_groups, ref_groups):
    """The shift (app position + shift = reference position) that matches the most pitches."""
    ref_positions = sorted(ref_groups)
    best = (-1, 0.0)
    steps = int(SHIFT_RANGE / POSITION_RESOLUTION)
    for k in range(-steps, steps + 1):
        shift = k * POSITION_RESOLUTION
        score = 0
        for position, notes in app_groups.items():
            match = nearest(ref_positions, position + shift, 0.06)
            if match is not None:
                score += len({n['midi'] for n in notes} & {n['midi'] for n in ref_groups[match]})
        if score > best[0]:
            best = (score, shift)
    return best[1]

def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('reference')
    parser.add_argument('app')
    parser.add_argument('--verbose', type=int, default=0, metavar='N', help='also print the first N matched onsets')
    args = parser.parse_args()

    ref_notes, ref_length, ref_measures = parse(args.reference)
    app_notes, app_length, app_measures = parse(args.app)
    ref_groups, app_groups = by_onset(ref_notes), by_onset(app_notes)
    if not ref_groups or not app_groups:
        sys.exit('one of the files has no notes')

    shift = best_shift(app_groups, ref_groups)
    ref_positions = sorted(ref_groups)

    used, matched, extra = set(), [], 0
    for position, notes in app_groups.items():
        match = nearest(ref_positions, position + shift, ONSET_TOLERANCE)
        if match is None or match in used:
            extra += 1
            continue
        used.add(match)
        matched.append((position, notes, match, ref_groups[match]))

    tp = fp = fn = octave_errors = exact_chords = same_duration = 0
    root_exact = root_class = 0
    right_pitch = right_place = 0
    for _, app, _, ref in matched:
        a, r = {n['midi'] for n in app}, {n['midi'] for n in ref}
        tp, fp, fn = tp + len(a & r), fp + len(a - r), fn + len(r - a)
        exact_chords += a == r
        octave_errors += sum(1 for x in a - r if any((x - y) % 12 == 0 for y in r - a))
        same_duration += abs(app[0]['dur'] - ref[0]['dur']) < 1e-6
        ref_places = {n['midi']: (n['string'], n['fret']) for n in ref}
        for n in app:
            if n['midi'] in ref_places:
                right_pitch += 1
                right_place += (n['string'], n['fret']) == ref_places[n['midi']]
        app_root, ref_root = min(a), min(r)
        root_exact += app_root == ref_root
        root_class += (app_root - ref_root) % 12 == 0
    fp += sum(len(n) for p, n in app_groups.items()) - sum(len(m[1]) for m in matched)
    fn += sum(len(ref_groups[q]) for q in ref_positions if q not in used)
    precision, recall = tp / max(1, tp + fp), tp / max(1, tp + fn)
    f1 = 2 * precision * recall / max(1e-9, precision + recall)

    def signatures(measures):
        seen = []
        for m in measures:
            sig = f"{m['beats']}/{m['beat_type']}"
            if not seen or seen[-1] != sig:
                seen.append(sig)
        return seen

    def complete(measures):
        return sum(1 for m in measures if abs(m['filled'] - m['length']) < 1e-6)

    def signature_runs(measures):
        runs, start = [], 0.0
        for m in measures:
            label = '4/4' if m['beat_type'] == 4 and m['beats'] % 4 == 0 else f"{m['beats']}/{m['beat_type']}"
            if not runs or runs[-1][1] != label:
                runs.append((start, label))
            start += m['length']
        return runs

    ref_sigs, app_sigs = signatures(ref_measures), signatures(app_measures)
    ref_bar, app_bar = ref_measures[0]['length'], app_measures[0]['length']
    ref_runs, app_runs = signature_runs(ref_measures), signature_runs(app_measures)
    matched_runs = sum(
        1 for start, label in ref_runs
        if any(label == a_label and abs(start - a_start) <= RUN_TOLERANCE for a_start, a_label in app_runs)
    )
    signature_score = matched_runs / max(len(ref_runs), len(app_runs))
    length_error = abs(app_length - ref_length)

    def pct(part, whole):
        return f'{part / max(1, whole):.0%}'

    print(f'reference: {len(ref_notes)} notes at {len(ref_groups)} onsets')
    print(f'app:       {len(app_notes)} notes at {len(app_groups)} onsets')
    print(f'alignment: app + {shift:+.3f} quarters')
    print()
    print('STRUCTURE')
    print(f'  length          app {app_length:g} vs reference {ref_length:g} quarters '
          f'({length_error:g} apart, {length_error / ref_length:.1%})')
    print(f'  bars            app {len(app_measures)} vs reference {len(ref_measures)}'
          + ('' if app_bar == ref_bar else f'   (bar lengths differ: {app_bar:g} vs {ref_bar:g} quarters)'))
    fmt = lambda runs: ' -> '.join(f'{label}@{start:g}' for start, label in runs)
    print(f'  time signature  app {fmt(app_runs)}')
    print(f'                  ref {fmt(ref_runs)}   ({matched_runs}/{len(ref_runs)} stretches found; 4/4 and 8/4 count as the same)')
    print('BARS')
    print(f'  complete        app {complete(app_measures)}/{len(app_measures)} ({pct(complete(app_measures), len(app_measures))})'
          f'   reference {complete(ref_measures)}/{len(ref_measures)}')
    rest_share = lambda ms: sum(m['resting'] for m in ms) / max(1e-9, sum(m['length'] for m in ms))
    print(f'  time spent in rests   app {rest_share(app_measures):.0%} vs reference {rest_share(ref_measures):.0%}'
          f'   (bars are padded with rests, so "complete" alone is easy to reach)')
    incomplete = [m for m in app_measures if abs(m['filled'] - m['length']) >= 1e-6]
    if incomplete:
        shown = ', '.join(f"{m['number']} ({m['filled']:g}/{m['length']:g})" for m in incomplete[:8])
        print(f'  incomplete bars {shown}{" ..." if len(incomplete) > 8 else ""}')
    print('ONSETS')
    print(f'  recall {len(matched) / len(ref_groups):.0%} ({len(matched)}/{len(ref_groups)})   '
          f'precision {len(matched) / len(app_groups):.0%} ({len(matched)}/{len(app_groups)})   extra {extra}')
    print('ROOT NOTES (lowest note of each matched chord)')
    print(f'  exact pitch     {pct(root_exact, len(matched))} ({root_exact}/{len(matched)})')
    print(f'  any octave      {pct(root_class, len(matched))} ({root_class}/{len(matched)})')
    print(f'  of all reference onsets, exact root found  {pct(root_exact, len(ref_groups))}')
    print('DURATIONS')
    print(f'  {pct(same_duration, len(matched))} equal to the reference on matched onsets')
    app_durations = collections.Counter(round(n['dur'], 3) for n in app_notes).most_common(6)
    ref_durations = collections.Counter(round(n['dur'], 3) for n in ref_notes).most_common(6)
    print(f'  app lengths {app_durations}')
    print(f'  ref lengths {ref_durations}')
    print('FINGERING (strings and frets)')
    print(f'  notes with the right pitch on your exact string and fret  {pct(right_place, right_pitch)} ({right_place}/{right_pitch})')
    print('CHORDS AND NOTES (strictest)')
    print(f'  chords exactly right {pct(exact_chords, len(matched))} ({exact_chords}/{len(matched)})')
    print(f'  notes   precision {precision:.2f}  recall {recall:.2f}  F1 {f1:.2f}   (hit {tp}, wrong/extra {fp}, missed {fn})')
    print(f'  octave-class mistakes {octave_errors}')
    for position, app, match, ref in matched[:args.verbose]:
        print(f'  q={match:7.3f}  ref {sorted(n["midi"] for n in ref)}  app {sorted(n["midi"] for n in app)}')

    onset_recall, onset_precision = len(matched) / len(ref_groups), len(matched) / len(app_groups)
    scores = {
        'length': max(0.0, 1 - length_error / ref_length),
        'time signature': signature_score,
        'complete bars': complete(app_measures) / len(app_measures),
        'onsets': 2 * onset_recall * onset_precision / max(1e-9, onset_recall + onset_precision),
        'root notes': root_exact / max(1, len(matched)),
        'durations': same_duration / max(1, len(matched)),
        'chords': exact_chords / max(1, len(matched)),
        'fingering': right_place / max(1, right_pitch),
    }
    total_weight = sum(WEIGHTS.values())
    print()
    print(f'{"OVERALL SCORE":<18}{"score":>8}{"weight":>9}{"points":>9}')
    for name, weight in WEIGHTS.items():
        print(f'  {name:<16}{scores[name]:>8.0%}{weight:>9g}{scores[name] * weight:>9.1f}')
    overall = sum(scores[name] * weight for name, weight in WEIGHTS.items()) / total_weight
    print(f'  {"overall":<16}{"":>8}{total_weight:>9g}{overall * total_weight:>9.1f}   = {overall:.0%}')

if __name__ == '__main__':
    main()
