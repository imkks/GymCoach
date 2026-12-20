import numpy as np
from .schema import KP


def angle(a, b, c):
    '''Angle at b in degrees between segments b->a and b->c. Inputs are (T, 2) arrays.'''
    ba, bc = a - b, c - b
    cos = (ba * bc).sum(-1) / (np.linalg.norm(ba, axis=-1) * np.linalg.norm(bc, axis=-1) + 1e-9)
    return np.degrees(np.arccos(np.clip(cos, -1, 1)))


def trunk_lean(xy):
    '''Angle of the hip-to-shoulder line from vertical in degrees (0 = upright). Side view.'''
    sho = xy[:, [KP['l_sho'], KP['r_sho']]].mean(axis=1)
    hip = xy[:, [KP['l_hip'], KP['r_hip']]].mean(axis=1)
    d = sho - hip
    return np.degrees(np.arctan2(np.abs(d[:, 0]), -d[:, 1]))


def pick_side(conf):
    '''In a side view, use the body side the camera sees best.'''
    l = conf[:, [KP['l_sho'], KP['l_hip'], KP['l_knee'], KP['l_ank']]].mean()
    r = conf[:, [KP['r_sho'], KP['r_hip'], KP['r_knee'], KP['r_ank']]].mean()
    return 'l' if l >= r else 'r'


def joint(xy, side, name):
    return xy[:, KP[side + '_' + name]]
