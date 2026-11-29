import { useEffect, useState } from 'react';
import {
    Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, List,
    ListItem, Typography
} from '@mui/material';
import postApi from '../../../../api/postApi.ts';
import type { PostResponse } from '../../../../api/types/post.ts';
import useDonations from '../../../../hooks/useDonations.ts';

interface SubmitDonationDialogProps {
    open: boolean;
    onClose: () => void;
}

/**
 * TODO(student): Implement the "create donation batch" flow: let the user
 * pick not-yet-donated posts (postApi.findAll with donated=false), review
 * their content, and create the batch via useDonations().onCreate.
 */
const SubmitDonationDialog = ({ open, onClose }: SubmitDonationDialogProps) => {
    const { onCreate } = useDonations();
    const [posts, setPosts] = useState<PostResponse[]>([]);
    const [selected, setSelected] = useState<Set<number>>(new Set());

    useEffect(() => {
        if (!open) {
            return;
        }
        void (async () => {
            const response = await postApi.findAll({ donated: false }, 0, 100);
            setPosts(response.data.content);
            setSelected(new Set());
        })();
    }, [open]);

    const toggle = (id: number) => {
        setSelected((prev) => {
            const next = new Set(prev);
            next.has(id) ? next.delete(id) : next.add(id);
            return next;
        });
    };

    const handleSubmit = async () => {
        await onCreate({ postIds: Array.from(selected) });
        onClose();
    };

    return (
        <Dialog open={open} onClose={onClose} fullWidth maxWidth='md'>
            <DialogTitle>New Donation Batch</DialogTitle>
            <DialogContent>
                {posts.length === 0 && (
                    <Typography color='text.secondary'>No undonated posts available.</Typography>
                )}
                <List dense>
                    {posts.map((post) => (
                        <ListItem key={post.id}>
                            <FormControlLabel
                                control={<Checkbox checked={selected.has(post.id)} onChange={() => toggle(post.id)}/>}
                                label={`${post.authorHandle ?? 'unknown'}: ${(post.content ?? '').slice(0, 80)}`}
                            />
                        </ListItem>
                    ))}
                </List>
            </DialogContent>
            <DialogActions>
                <Button onClick={onClose}>Cancel</Button>
                <Button variant='contained' disabled={selected.size === 0} onClick={handleSubmit}>
                    Create Batch
                </Button>
            </DialogActions>
        </Dialog>
    );
};

export default SubmitDonationDialog;