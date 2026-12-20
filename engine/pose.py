import cv2
import numpy as np


class RTMLibPose:
    '''RTMW whole-body via rtmlib (ONNX). Returns COCO-17 body keypoints for every person.'''
    def __init__(self, mode='balanced', device='cuda'):
        from rtmlib import Wholebody
        self.model = Wholebody(to_openpose=False, mode=mode,
                               backend='onnxruntime', device=device)

    def __call__(self, frame):
        kpts, scores = self.model(frame)
        if kpts is None or len(kpts) == 0:
            return np.zeros((0, 17, 2)), np.zeros((0, 17))
        return np.asarray(kpts)[:, :17, :2], np.asarray(scores)[:, :17]


class MediaPipePose:
    '''Single-person CPU/mobile-parity backend. Maps the 33 MediaPipe landmarks to COCO-17.
    Supports both the legacy mp.solutions.pose API and the newer mediapipe.tasks PoseLandmarker
    API (auto-downloading the .task model on first run if needed).'''
    MAP = [0, 2, 5, 7, 8, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28]
    MODEL_URLS = {
        0: 'https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task',
        1: 'https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/latest/pose_landmarker_full.task',
        2: 'https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_heavy/float16/latest/pose_landmarker_heavy.task',
    }

    def __init__(self, complexity=2, model_path=None):
        import mediapipe as mp
        self._mp = mp
        self._ts_ms = 0
        if hasattr(mp, 'solutions') and hasattr(mp.solutions, 'pose') and model_path is None:
            self._mode = 'solutions'
            self.pose = mp.solutions.pose.Pose(static_image_mode=False,
                                               model_complexity=complexity,
                                               min_detection_confidence=0.5,
                                               min_tracking_confidence=0.5)
        else:
            import os
            import urllib.request
            from mediapipe.tasks import python as mp_python
            from mediapipe.tasks.python import vision
            if model_path is None:
                url = self.MODEL_URLS.get(complexity, self.MODEL_URLS[2])
                cache_dir = os.path.expanduser('~/.cache/mediapipe')
                os.makedirs(cache_dir, exist_ok=True)
                model_path = os.path.join(cache_dir, os.path.basename(url))
                if not os.path.exists(model_path):
                    urllib.request.urlretrieve(url, model_path)
            opts = vision.PoseLandmarkerOptions(
                base_options=mp_python.BaseOptions(model_asset_path=model_path),
                running_mode=vision.RunningMode.VIDEO,
                num_poses=1,
                min_pose_detection_confidence=0.5,
                min_pose_presence_confidence=0.5,
                min_tracking_confidence=0.5,
            )
            self._mode = 'tasks'
            self.pose = vision.PoseLandmarker.create_from_options(opts)

    def __call__(self, frame):
        h, w = frame.shape[:2]
        rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
        if self._mode == 'solutions':
            res = self.pose.process(rgb)
            if not res.pose_landmarks:
                return np.zeros((0, 17, 2)), np.zeros((0, 17))
            lm = res.pose_landmarks.landmark
        else:
            self._ts_ms += 33
            mp_img = self._mp.Image(image_format=self._mp.ImageFormat.SRGB, data=rgb)
            res = self.pose.detect_for_video(mp_img, self._ts_ms)
            if not res.pose_landmarks:
                return np.zeros((0, 17, 2)), np.zeros((0, 17))
            lm = res.pose_landmarks[0]
        xy = np.array([[lm[i].x * w, lm[i].y * h] for i in self.MAP])[None]
        conf = np.array([getattr(lm[i], 'visibility', 1.0) or 0.0 for i in self.MAP])[None]
        return xy, conf
