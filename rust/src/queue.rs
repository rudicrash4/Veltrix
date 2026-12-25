//! Bounded priority queue: lane 0 is sent first.
use std::collections::VecDeque;
use std::sync::{Condvar, Mutex};
use std::time::Duration;

pub const LANES: usize = 5;
pub const VIDEO_LANE: usize = 3;
/// Video is kept short so a slow network drops frames instead of building latency.
pub const VIDEO_CAP: usize = 3;

#[derive(Default)]
struct State {
    lanes: [VecDeque<Vec<u8>>; LANES],
    closed: bool,
}

pub struct Queue {
    state: Mutex<State>,
    ready: Condvar,
    cap: usize,
}

impl Queue {
    pub fn new(cap: usize) -> Self {
        Queue { state: Mutex::default(), ready: Condvar::new(), cap: cap.max(1) }
    }

    pub fn push(&self, priority: usize, item: Vec<u8>) -> bool {
        let mut s = self.state.lock().unwrap();
        let lane = priority.min(LANES - 1);
        let cap = if lane == VIDEO_LANE { self.cap.min(VIDEO_CAP) } else { self.cap };
        if s.closed || s.lanes[lane].len() >= cap {
            return false;
        }
        s.lanes[lane].push_back(item);
        self.ready.notify_one();
        true
    }

    pub fn pop(&self, timeout: Duration) -> Option<Vec<u8>> {
        let s = self.state.lock().unwrap();
        let (mut s, _) = self
            .ready
            .wait_timeout_while(s, timeout, |s| !s.closed && s.lanes.iter().all(VecDeque::is_empty))
            .unwrap();
        s.lanes.iter_mut().find_map(VecDeque::pop_front)
    }

    /// Stops accepting input; already queued items can still be drained.
    pub fn close(&self) {
        self.state.lock().unwrap().closed = true;
        self.ready.notify_all();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn video_lane_is_short() {
        let q = Queue::new(100);
        for _ in 0..VIDEO_CAP {
            assert!(q.push(VIDEO_LANE, vec![1]));
        }
        assert!(!q.push(VIDEO_LANE, vec![1]));
        assert!(q.push(4, vec![1]));
    }

    #[test]
    fn priority_bounds_close() {
        let q = Queue::new(1);
        assert!(q.push(4, vec![4]));
        assert!(q.push(0, vec![0]));
        assert!(!q.push(0, vec![9]));
        assert_eq!(q.pop(Duration::ZERO), Some(vec![0]));
        q.close();
        assert!(!q.push(1, vec![1]));
        assert_eq!(q.pop(Duration::from_secs(5)), Some(vec![4]));
        assert_eq!(q.pop(Duration::from_secs(5)), None);
    }
}
